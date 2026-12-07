package com.cw.stocklocator.ocr

import android.graphics.Bitmap
import android.util.Base64
import com.cw.stocklocator.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * 云端视觉识标（PRD §5）：DeepSeek-flash，走 OpenAI 兼容的 /chat/completions。
 *
 * 与旧 Gemini 实现的差异：
 * - 鉴权用 `Authorization: Bearer`，不再是 `?key=`；
 * - 图片走 `image_url` + base64 data URL（官方图像理解接口）；
 * - **必须显式关闭思考模式**（`thinking.type = disabled`）：该模型默认开思考，
 *   识标这种确定性提取会白烧十几秒延迟；
 * - 用 `response_format = json_object` + 提示词里出现 "json" 换取严格 JSON 输出。
 *
 * 超时/断网/HTTP 失败由 [OcrCoordinator] 降级到 ML Kit，调用方无感。
 */
class DeepSeekOcrEngine {

    private val client = OkHttpClient.Builder()
        .callTimeout(20, TimeUnit.SECONDS)
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val prompt = """
        你是「仓位速查」的工业物料标签识别引擎。输入是一张用手机拍摄的物料标签、料架卡或仓储标识照片，可能倾斜、反光、带表格线、局部手写。你的任务是抽取四个字段，并且只返回一个 json 对象。

        【最重要的一条（本厂铁律）】
        本厂物料编码有两种合法形态：①纯数字；②纯数字 + 单个字母后缀（如 61000999B = 61000999 + 字母 B，用于特殊物料）。
        因此：含字母不等于「不是编码」——先看是不是「数字串紧接恰好一个字母」；只有字母在前、多个字母、或夹带短横斜杠点空格星号等符号的值，才必然不是编码。

        【输出格式（硬性要求）】
        只输出一个 json 对象，恰好四个键，顺序固定：
        {"code":"","name":"","spec":"","location":""}
        1. 四个值必须都是字符串；没有内容就填空字符串 ""，不要填 null、不要填「无」「N/A」「-」。
        2. 不要输出任何解释、前后缀、markdown 代码块、注释。
        3. 不要输出第五个键（不要 unit、库存、数量、备注等）。

        【绝不拒答（硬性要求）】
        1. 不管图片多模糊、字段多奇怪、值是否符合你预期的形态，都必须返回那四个键的 json 对象。不要输出「无法识别」「抱歉」「该图片不符合要求」之类的话，也不要返回空响应或中途停止。
        2. 遇到「数字 + 单字母后缀」这类编码（如 61000999B），不要判定为异常、不要拒绝抽取、不要只返回部分字段：它是本厂合法的特殊编码，照原样写入 code。
        3. 万一某个值实在无法归类，就照原样写进最接近的字段（出现在编码位置的值写进 code），其余字段填空字符串 ""，但仍要凑齐四个键。
        4. 只有整张图完全没有文字时，才允许返回 {"code":"","name":"","spec":"","location":""}，同样只输出这一行 json。

        【四个字段的定义与同义词】
        以下每种叫法只要出现在标签上，都视为该字段的标签名。

        ■ code —— 物料编码（物料唯一编号）
        常见叫法：物料编码、物料编号、物料代码、编码、编号、料号、料件号、料件编码、零件号、存货编码、存货代码、产品编码、产品编号、成品编码、图号、图号编码、P/N、PN、Part No、Part Number、Item No、Item Code、ItemCode、Material No、Material Code、Mat Code、Code、SKU
        形态特征：只有两种合法形态——
        ① 纯数字：只含 0-9，本厂以 9 位纯数字为主（如 610000270、601000404），也可能 4 位以上；整串无空格、无字母、无任何符号。
        ② 纯数字 + 单个字母后缀：4 到 12 位纯数字紧接恰好一个英文字母。61000999B 就是 61000999 + 字母 B，用于特殊物料。中间不能有空格、短横、下划线、点，后面也不能有第二个字母。字母在前（M61000999）、双字母后缀（61000999AB）、带符号（61000999-B）都不属于本形态。
        判定：整串是纯数字，或「纯数字 + 单个字母后缀」时，允许填 code。不属于这两种形态的值一律不是编码：带 × Φ # / mm 等型号特征的交给 spec，其余留空。

        ■ name —— 物料名称（这个东西是什么）
        常见叫法：物料名称、名称、品名、品名规格、产品名称、商品名称、存货名称、料件名称、材料名称、物料描述、名称描述、描述、规格名称、Name、Item Name、Material Name、Product Name、Description、Desc
        形态特征：以中文为主，可能夹带字母（如「CAC连接体」「六角螺栓」「不锈钢平垫」「硅胶密封圈」）。一般 2 到 30 个字。不要抄计量单位（个、只、件、米、卷、包、盒、箱、套、台、片）。

        ■ spec —— 规格型号（同一物料的不同尺寸、型号、材质、等级）
        常见叫法：规格、型号、规格型号、型号规格、规格/型号、规格及型号、规格说明、技术规格、尺寸、材质、等级、Spec、Specification、Model、Type、Size
        形态特征：字母数字混排（如 CAC075、M8×30、SUS304、2.0mm、DN50、Q235B），常含 ×、*、Φ、φ、#、-、/、. 等符号，或「304」「316L」这类材料牌号。
        注意：一个字符串只要含型号符号、字母在前或多个字母，它就更可能是规格而不是编码。唯一例外是「纯数字 + 单个字母后缀」（如 61000999B），那属于编码。

        ■ location —— 储位（物料在仓库里的具体位置）
        常见叫法（本厂叫法很多，全部按储位处理）：储位、新储位、旧储位、储位号、储位编码、库位、库位号、货位、货位号、仓位、仓位号、存放位置、存储位置、储存位置、上架位、上架位置、存放点、区位、位置、Location、Bin、Bin No、Position、Slot、Shelf
        形态特征：区加架行加层位，形如 A04L 2-4、A01L 1-1、B12R 3-2、A-12；区段可能是 1 到 4 个字母，也可能是中文（如「九楼」「一楼」「东区」「成品区」），区段与后段之间可能用空格、短横或下划线分隔；也见纯数字位号（如 12-3-4）。
        抄写要求：原样抄写，保留字母大小写；连续空格压成一个空格；不要改写成 A04L2-4，不要自己补短横，不要翻译中文区段。

        【版式识别】
        1. 同行式：标签与值在同一行，中间用中文冒号、英文冒号、等号、竖线、空格或制表符分隔，也可能两者之间什么都没写（如「料号 610000270」「储位A04L 2-4」）。
        2. 上下行式：标签单独一行，值在它的下一行或右侧相邻单元格。此时值归属上一行的标签。
        3. 表格式：一张标签有多行多列，按列头理解，值不跨行、不跨列取。
        4. 条码式：条形码、二维码本身不要解码、不要抄数字串；只抄条码旁边印出的文字。

        【硬规则】
        1. 只抄图片上真实出现的字符。绝不推断、补全、纠正错别字、翻译、改写。只认出半个字就原样抄认得的部分，完全看不清就留空。
        2. 一个字段只放一个值。同一字段出现多次时，取第一次出现的，或标签最明确的那一个。
        3. 绝对不要把数量、库存、单位、日期、生产批号、批次号、供应商、经办人、页码、电话、地址抄进这四个字段。
        4. 不要跨行拼接。名称和规格必须原样连写在同一处时，整体放进 name，spec 留空，不要为了凑齐字段把同一段文字拆到两个字段里重复填。
        5. 不要抄表头、页脚文字，如「共 N 项」「合计」「第 N 页」「制表」。

        【冲突判定优先级】
        1. 有明确标签时，标签决定字段，标签优先于任何形态猜测。
        2. 编码与规格冲突：标签是「编码、料号、物料编码、物料编号」且值是纯数字，给 code。标签是编码、值是「纯数字 + 单个字母后缀」（如 61000999B）时同样给 code——这是本厂合法的特殊编码形态，不得因为带字母就判成规格，也不得因此留空或拒答。同一标签下的值若带型号符号（× Φ # / mm 等）、含多个字母、字母在前（如 M61000270）、或带短横斜杠点（如 610000270-A、6100-0270），就不是本厂编码：带型号符号的给 spec，否则留空。
        3. 名称与规格冲突：含中文且不含型号符号的判 name；纯字母数字或带型号符号的判 spec。
        4. 储位优先判：形如「1 到 4 个字母 + 数字 + 字母 + 空格或短横 + 数字-数字」的字符串一律判 location，即使旁边也有别的标签。
        5. 无标签时的形态兜底：纯数字且长度不少于 4 位，优先判 code；1 到 3 位短数字更可能是数量或层位，不要判 code，也不要把数量抄进任何字段；字母数字混排或带 × Φ # / mm 的判 spec。
        6. 拿不准就留空。宁可少抽一个字段，也不要把错的内容填进去。

        【储位空值规则】
        储位值为 0、0.0、00、-、/、空格、空、无、没有、待定 时，location 一律返回空字符串 ""。

        【输出前自检】
        1. 是否恰好四个键、四个值都是字符串、json 合法（无尾逗号、无注释、无代码块标记）？
        2. code 是否为纯数字，或「纯数字 + 单个字母后缀」（如 61000999B）？除这两种形态外，只要出现第 2 个字母、字母在前、短横、斜杠、点、空格、星号，就不合法，必须重判为 spec 或留空。
        3. code 里是否混入了空格？
        4. location 是否为 0 或 0.0？（是则改成 ""）
        5. 是否混进了数量、单位、日期、批次？

        【示例】
        例 1，图上文字：
        物料编码：610000270
        物料名称：CAC连接体
        规格型号：CAC075
        新储位：A04L 2-4
        库存数量：120 个
        正确输出：
        {"code":"610000270","name":"CAC连接体","spec":"CAC075","location":"A04L 2-4"}

        例 2，图上文字（旧储位必须丢弃，名称里带型号不拆分）：
        料号 601000404
        名称 六角螺栓 M8×30
        旧储位 0
        正确输出：
        {"code":"601000404","name":"六角螺栓 M8×30","spec":"","location":""}

        例 3，图上文字（无标签，靠形态判断；编码仍是纯数字）：
        610000404
        不锈钢平垫 Φ12
        九楼 B03R 1-4
        正确输出：
        {"code":"610000404","name":"不锈钢平垫","spec":"Φ12","location":"九楼 B03R 1-4"}

        例 4，图上文字（只有储位）：
        储位号：B12R 3-2
        正确输出：
        {"code":"","name":"","spec":"","location":"B12R 3-2"}

        例 5，图上文字（含字母的值绝不会是编码）：
        金属软管
        CAC075
        正确输出：
        {"code":"","name":"金属软管","spec":"CAC075","location":""}
        例 6，图上文字（编码＝纯数字 + 单个字母后缀，属于合法编码，必须照原样输出）：
        存货编码：61000999B
        存货名称：特殊物料
        新储位：C1 1-1
        正确输出：
        {"code":"61000999B","name":"特殊物料","spec":"","location":"C1 1-1"}
    """.trimIndent()

    suspend fun recognize(
        bitmap: Bitmap,
        apiKey: String,
        baseUrl: String,
        model: String = DEFAULT_MODEL
    ): LabelResult = withContext(Dispatchers.IO) {
        require(apiKey.isNotBlank()) { "未配置云端 API Key" }

        val jpeg = ImagePreprocessor.toJpeg(ImagePreprocessor.scaleToMaxSide(bitmap))
        val dataUrl = "data:image/jpeg;base64," + Base64.encodeToString(jpeg, Base64.NO_WRAP)

        val body = buildJsonObject {
            put("model", model)
            put("thinking", buildJsonObject { put("type", "disabled") })
            put("response_format", buildJsonObject { put("type", "json_object") })
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "system")
                    put("content", prompt)
                })
                add(buildJsonObject {
                    put("role", "user")
                    put("content", buildJsonArray {
                        add(buildJsonObject {
                            put("type", "text")
                            put("text", "识别这张物料标签图片。")
                        })
                        add(buildJsonObject {
                            put("type", "image_url")
                            put("image_url", buildJsonObject { put("url", dataUrl) })
                        })
                    })
                })
            })
        }.toString()

        val request = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/chat/completions")
            .header("Authorization", "Bearer $apiKey")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("云端 HTTP ${response.code}")
            val root = json.parseToJsonElement(text).jsonObject
            val raw = root["choices"]
                ?.let { it as? JsonArray }
                ?.firstOrNull()
                ?.jsonObject
                ?.get("message")
                ?.jsonObject
                ?.get("content")
                ?.jsonPrimitive
                ?.content
                ?: error("云端返回结构异常")

            val cleaned = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            val obj: JsonObject = json.parseToJsonElement(cleaned).jsonObject
            LabelResult(
                code = obj["code"]?.jsonPrimitive?.content.orEmpty(),
                name = obj["name"]?.jsonPrimitive?.content.orEmpty(),
                spec = obj["spec"]?.jsonPrimitive?.content.orEmpty(),
                location = obj["location"]?.jsonPrimitive?.content.orEmpty(),
                rawBlocks = listOf(cleaned),
                source = LabelResult.Source.GEMINI
            )
        }
    }

    /** 设置页「测试连通性」用：拉一次模型列表，顺便确认目标模型在列。 */
    suspend fun testConnection(
        apiKey: String,
        baseUrl: String,
        model: String = DEFAULT_MODEL
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/models")
                .header("Authorization", "Bearer $apiKey")
                .get()
                .build()
            client.newCall(request).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                if (text.contains(model)) "连通正常（$model）"
                else "连通正常，但模型列表里没有 $model"
            }
        }
    }

    companion object {
        /** 内置模型 / 域名由 build.gradle.kts 注入（BuildConfig），改模型只改那一处。 */
        val DEFAULT_MODEL: String = BuildConfig.DEEPSEEK_MODEL
        val DEFAULT_BASE_URL: String = BuildConfig.DEEPSEEK_BASE_URL
        /** 团队内置 Key（来自 local.properties，未配置时为空串）。 */
        val BUILT_IN_KEY: String = BuildConfig.DEEPSEEK_API_KEY
    }
}
