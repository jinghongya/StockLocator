package com.cw.stocklocator.ui.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.ExifInterface
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.cw.stocklocator.data.db.LocationEntity

import com.cw.stocklocator.util.NaturalOrder
import com.cw.stocklocator.ui.AppViewModel
import com.cw.stocklocator.ui.components.BarTextAction
import com.cw.stocklocator.ui.MaterialForm
import com.cw.stocklocator.ui.theme.AppColor
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private suspend fun obtainProvider(context: Context): ProcessCameraProvider =
    suspendCancellableCoroutine { cont ->
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                cont.resume(future.get())
            } catch (t: Throwable) {
                cont.resumeWithException(t)
            }
        }, ContextCompat.getMainExecutor(context))
    }

private fun exifRotation(file: File): Int = runCatching {
    when (ExifInterface(file.absolutePath).getAttributeInt(
        ExifInterface.TAG_ORIENTATION,
        ExifInterface.ORIENTATION_NORMAL
    )) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90
        ExifInterface.ORIENTATION_ROTATE_180 -> 180
        ExifInterface.ORIENTATION_ROTATE_270 -> 270
        else -> 0
    }
}.getOrDefault(0)

/**
 * 识标拍照抽屉（底部弹出、浅色底）：
 * 半透明遮罩 + 顶部圆角 28dp 的底部抽屉；抽屉内为
 * 顶栏 → 取景卡（四角取景框 + 中央虚线识别区 + 快门）→ 识别结果预览卡 → 底部操作条。
 * 识别完成后停在抽屉内核对，点「确认回填」才进编辑表单。
 */
@Composable
fun CameraSheet(vm: AppViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val previewView = remember { PreviewView(context) }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var capture by remember { mutableStateOf<ImageCapture?>(null) }
    var torchOn by remember { mutableStateOf(false) }
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { ok -> granted = ok }

    LaunchedEffect(Unit) {
        if (!granted) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    LaunchedEffect(granted) {
        if (!granted) return@LaunchedEffect
        runCatching {
            val p = obtainProvider(context)
            val previewUseCase = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }
            val captureUseCase = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .build()
            p.unbindAll()
            val cam = p.bindToLifecycle(
                lifecycleOwner,
                CameraSelector.DEFAULT_BACK_CAMERA,
                previewUseCase,
                captureUseCase
            )
            provider = p
            camera = cam
            capture = captureUseCase
        }.onFailure { vm.showToast("相机启动失败：${it.message}") }
    }

    DisposableEffect(Unit) {
        onDispose { runCatching { provider?.unbindAll() } }
    }

    val preview = vm.ocrPreview


    var pickerOpen by remember { mutableStateOf(false) }
    // 点击锚点：储位行的根坐标矩形 + 本次点击在该行内的 x（决定面板向右偏移量）
    var rowRect by remember { mutableStateOf(Rect.Zero) }
    var tapX by remember { mutableStateOf(0f) }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    // 底部操作条顶边 + 面板是否压住操作条（压住则淡出操作条，避免半截按钮文字）
    var actionsTopPx by remember { mutableStateOf(Int.MAX_VALUE) }
    var pickerCoversActions by remember { mutableStateOf(false) }
    val localDensity = LocalDensity.current
    val repo by vm.repoState.collectAsState()

    BackHandler(enabled = true) {
        if (pickerOpen) pickerOpen = false else vm.closeCamera()
    }

    // 面板关闭后恢复操作条
    LaunchedEffect(pickerOpen) { if (!pickerOpen) pickerCoversActions = false }

    // 抽屉入场：遮罩淡入 + 抽屉自底部上滑
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { rootSize = it.size }
    ) {
        // 半透明遮罩：点击空白处关闭抽屉
        AnimatedVisibility(
            visible = shown,
            enter = fadeIn(animationSpec = tween(durationMillis = 200)),
            exit = ExitTransition.None
        ) {
            val scrimInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.38f))
                    .clickable(
                        interactionSource = scrimInteraction,
                        indication = null,
                        onClick = vm::closeCamera
                    )
            )
        }

        // 底部抽屉：顶部圆角 28dp + 向上轻阴影 + 内容区避开手势条
        AnimatedVisibility(
            visible = shown,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
            ),
            exit = ExitTransition.None
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.88f)
                    .shadow(
                        elevation = 20.dp,
                        shape = sheetShape,
                        ambientColor = Color.Black.copy(alpha = 0.10f),
                        spotColor = Color.Black.copy(alpha = 0.26f)
                    )
                    .clip(sheetShape)
                    .background(AppColor.Background)
                    .navigationBarsPadding()
                    .pointerInput(Unit) {
                        // 抽屉正文本身不响应点击，拦截穿透，避免误关整个抽屉
                        detectTapGestures { }
                    }
            ) {
                // 顶栏：标题 + 副标 + 手电筒 / 关闭
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 8.dp, top = 20.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "识标录入",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = AppColor.TextPrimary,
                            maxLines = 1
                        )
                        Text(
                            text = "拍照自动识别 编码/名称/规格/储位",
                            fontSize = 11.sp,
                            color = AppColor.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BarTextAction(
                        text = if (torchOn) "🔆 手电筒" else "🔅 手电筒",
                        onClick = {
                            torchOn = !torchOn
                            runCatching { camera?.cameraControl?.enableTorch(torchOn) }
                        },
                        color = if (torchOn) AppColor.LocationAmber else AppColor.TextSecondary
                    )
                    BarTextAction(
                        text = "关闭",
                        onClick = vm::closeCamera,
                        color = AppColor.TextSecondary
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                ) {

                    // 取景卡：高度随抽屉自适应（weight），保证一屏装完
                    CameraCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        previewView = previewView,
                        granted = granted,
                        onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        recognizing = vm.recognizing,
                        cameraReady = capture != null,
                        locationHint = preview?.location?.takeIf { it.isNotBlank() },
                        onShutter = {
                            val useCase = capture ?: return@CameraCard
                            val file = File(
                                context.cacheDir,
                                "capture_${System.currentTimeMillis()}.jpg"
                            )
                            val options = ImageCapture.OutputFileOptions.Builder(file).build()
                            useCase.takePicture(
                                options,
                                ContextCompat.getMainExecutor(context),
                                object : ImageCapture.OnImageSavedCallback {
                                    override fun onError(exception: ImageCaptureException) {
                                        vm.showToast("拍照失败：${exception.message}")
                                    }

                                    override fun onImageSaved(results: ImageCapture.OutputFileResults) {
                                        runCatching {
                                            val bytes = file.readBytes()
                                            vm.recognizeCapture(bytes, exifRotation(file))
                                        }.onFailure {
                                            vm.showToast("读取照片失败")
                                        }
                                    }
                                }
                            )
                        }
                    )

                    // 让出快门向下外溢的 26dp，避免压到回填卡片
                    Spacer(Modifier.height(40.dp))

                    // 回填卡片：常驻在取景框下方，未识别时显示占位
                    OcrPreviewCard(
                        form = preview ?: MaterialForm(),
                        filled = vm.ocrFilledFields,
                        placeholder = if (granted) "对准标签点快门，识别结果自动填入此处"
                        else "需要相机权限才能识标",
                        // 识别回填后：点储位栏弹出储位子弹窗
                        expanded = pickerOpen,
                        onLocationClick = if (preview == null) null else ({ pickerOpen = true }),
                        onLocationBounds = { rowRect = it },
                        onLocationTapX = { tapX = it }
                    )

                    // 回填卡片与底部操作条之间的留白（v1.0.31：由 58dp 收窄到 22dp）
                    Spacer(Modifier.height(22.dp))
                }

                Spacer(Modifier.height(16.dp))
                // 面板越过操作条时淡出操作条：避免出现被面板底边切掉半截的按钮文字
                val actionsAlpha by animateFloatAsState(
                    targetValue = if (pickerCoversActions) 0f else 1f,
                    animationSpec = tween(durationMillis = 160),
                    label = "actionsAlpha"
                )
                BottomActions(
                    enabled = preview != null,
                    onConfirm = vm::confirmOcrPreview,
                    onRetake = vm::discardOcrPreview,
                    modifier = Modifier
                        .padding(horizontal = 20.dp)
                        .onGloballyPositioned { actionsTopPx = it.boundsInRoot().top.toInt() }
                        .alpha(actionsAlpha)
                )
                // v1.0.31：操作条与屏幕底部的间距由 18dp 加到 36dp，操作条整体上移
                Spacer(Modifier.height(36.dp))
            }
        }

        // 储位子弹窗：自储位栏下方弹出，浮于抽屉内容之上（不改变抽屉本身布局）
        if (pickerOpen) {
            val anchorY = rowRect.bottom + with(localDensity) { 6.dp.toPx() }
            // 窗口高度含底部系统栏内边距（本机 48px），不扣掉面板底边会溢出屏幕
            val bottomInsetPx = WindowInsets.safeDrawing.getBottom(localDensity)
            val availableBottomPx = rootSize.height - bottomInsetPx
            // 向右偏移：t = 点击点在本行内的相对位置(0..1，tapX 为行内局部 x)，偏移 = 12dp × t，方向恒向右
            val tapT = if (rowRect.width > 0f) {
                (tapX / rowRect.width).coerceIn(0f, 1f)
            } else {
                0.5f
            }
            val panelShiftX = 12.dp * tapT
            Box(modifier = Modifier.fillMaxSize()) {
                // 点面板外关闭
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { pickerOpen = false }
                        )
                )
                LocationPicker(
                    locations = repo.locations,
                    selected = preview?.location.orEmpty(),
                    anchorTopPx = anchorY.toInt(),
                    availableBottomPx = availableBottomPx,
                    actionsTopPx = actionsTopPx,
                    onCoverActions = { pickerCoversActions = it },
                    onPick = {
                        vm.pickOcrLocation(it)
                        pickerOpen = false
                    },
                    onManualInput = {
                        vm.pickOcrLocation(it, persist = true)
                        pickerOpen = false
                    },
                    modifier = Modifier
                        .padding(start = 16.dp + panelShiftX, end = 16.dp - panelShiftX)
                )
            }
        }
    }
}

/** 取景卡：圆角预览 + 四角取景框 + 中央虚线识别区 + 压在下边缘的快门。 */
@Composable
private fun CameraCard(
    modifier: Modifier = Modifier,
    previewView: PreviewView,
    granted: Boolean,
    onRequestPermission: () -> Unit,
    recognizing: Boolean,
    cameraReady: Boolean,
    locationHint: String?,
    onShutter: () -> Unit
) {
    Box(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF1C1C1E))
        ) {
            if (granted) {
                AndroidView(
                    factory = {
                        previewView.apply {
                            scaleType = PreviewView.ScaleType.FILL_CENTER
                            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("需要相机权限才能识标", color = Color.White, fontSize = 14.sp)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "点此授权",
                        color = AppColor.OnInk,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(AppColor.Ink)
                            .clickable(onClick = onRequestPermission)
                            .padding(horizontal = 18.dp, vertical = 8.dp)
                    )
                }
            }

            // 四角取景框
            CornerBrackets(modifier = Modifier.fillMaxSize().padding(14.dp))

            // 中央虚线识别区
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.weight(1f))
                if (locationHint != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0x99000000))
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "📍 $locationHint",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth(0.62f)
                        .fillMaxHeight(0.44f)
                        .drawBehind {
                            drawRoundRect(
                                color = Color.White.copy(alpha = 0.9f),
                                cornerRadius = CornerRadius(10.dp.toPx()),
                                style = Stroke(
                                    width = 1.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(
                                        floatArrayOf(7.dp.toPx(), 5.dp.toPx())
                                    )
                                )
                            )
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = if (recognizing) "智能 OCR 识别中…" else "智能 OCR 取景中…",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = if (recognizing) "请稍候" else "请对准标签",
                        color = Color(0xCCFFFFFF),
                        fontSize = 11.sp
                    )
                }
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.height(28.dp))
            }
        }

        // 快门：白环 + 品牌黑圆
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset(y = 26.dp)
                .size(68.dp)
                .clip(CircleShape)
                .background(Color.White)
                .clickable(enabled = cameraReady && !recognizing, onClick = onShutter),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(if (cameraReady && !recognizing) AppColor.Ink else AppColor.TextTertiary),
                contentAlignment = Alignment.Center
            ) {
                if (recognizing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = AppColor.OnInk,
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(
                        text = "识标",
                        color = AppColor.OnInk,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

/** 四角 L 形取景框（左上 / 右上 / 左下 / 右下）。 */
@Composable
private fun CornerBrackets(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val len = 24.dp.toPx()
        val sw = 3.dp.toPx()
        val w = size.width
        val h = size.height
        val c = Color.White
        // 左上
        drawLine(c, Offset(0f, 0f), Offset(len, 0f), sw, StrokeCap.Round)
        drawLine(c, Offset(0f, 0f), Offset(0f, len), sw, StrokeCap.Round)
        // 右上
        drawLine(c, Offset(w, 0f), Offset(w - len, 0f), sw, StrokeCap.Round)
        drawLine(c, Offset(w, 0f), Offset(w, len), sw, StrokeCap.Round)
        // 左下
        drawLine(c, Offset(0f, h), Offset(len, h), sw, StrokeCap.Round)
        drawLine(c, Offset(0f, h), Offset(0f, h - len), sw, StrokeCap.Round)
        // 右下
        drawLine(c, Offset(w, h), Offset(w - len, h), sw, StrokeCap.Round)
        drawLine(c, Offset(w, h), Offset(w, h - len), sw, StrokeCap.Round)
    }
}

/** 识别结果预览卡：纯白卡片 + 中性黑投影做出悬浮立体感（无描边）。 */
@Composable
private fun OcrPreviewCard(
    form: MaterialForm,
    filled: Int,
    placeholder: String,
    modifier: Modifier = Modifier,
    expanded: Boolean = false,
    onLocationClick: (() -> Unit)? = null,
    onLocationBounds: ((Rect) -> Unit)? = null,
    onLocationTapX: ((Float) -> Unit)? = null
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            // 立体感只靠阴影：中性黑底影（无彩色描边），离底更远、边缘更实
            .shadow(
                elevation = 14.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.12f),
                spotColor = Color.Black.copy(alpha = 0.22f)
            )
            .clip(shape)
            .background(AppColor.Card)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .then(
                    if (onLocationClick != null) Modifier.clickable(onClick = onLocationClick)
                    else Modifier
                )
                // 只观察按下点，不消费事件：保留 clickable 的点击与涟漪
                .then(
                    if (onLocationTapX != null) Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            onLocationTapX(down.position.x)
                        }
                    } else Modifier
                )
                .onGloballyPositioned { onLocationBounds?.invoke(it.boundsInRoot()) }
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "📍 储位号",
                fontSize = 12.sp,
                color = AppColor.TextSecondary,
                modifier = Modifier.width(66.dp)
            )
            Text(
                // 已识别但储位为空（onLocationClick 非空 ⟺ preview 非空）时改引导语，其余状态不变
                text = form.location.ifBlank {
                    if (onLocationClick != null) "点击此处选择储位" else "未识别"
                },
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                // 已识别但储位为空时用品牌蓝，读作可点击提示；真正未识别仍是灰占位
                color = when {
                    form.location.isNotBlank() -> AppColor.LocationAmber
                    onLocationClick != null -> AppColor.PrimaryBlue
                    else -> AppColor.TextTertiary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (onLocationClick != null) {
                Text(
                    text = if (expanded) "⌃" else "⌄",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColor.TextTertiary,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(AppColor.Separator)
        )
        Spacer(Modifier.height(2.dp))
        PreviewRow("编码", form.code)
        PreviewRow("名称", form.name)
        PreviewRow("规格", form.spec)
        PreviewRow("库存数", form.stock)
        PreviewRow("备注", form.remark)
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (filled > 0) "已通过 OCR 自动识别填充 $filled 个字段" else placeholder,
            fontSize = 10.sp,
            color = if (filled > 0) AppColor.LocationAmber else AppColor.TextTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PreviewRow(label: String, value: String) {
    Row(
        modifier = Modifier.padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = AppColor.TextSecondary,
            modifier = Modifier.width(62.dp)
        )
        Text(
            text = value.ifBlank { "—" },
            fontSize = 14.sp,
            fontWeight = if (value.isBlank()) FontWeight.Normal else FontWeight.Medium,
            color = if (value.isBlank()) AppColor.TextTertiary else AppColor.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

/** 主行动按钮：品牌黑底白字。 */
@Composable
private fun PrimaryBar(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Box(
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (enabled) AppColor.Ink else AppColor.SearchFieldBg)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (enabled) AppColor.OnInk else AppColor.TextTertiary,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

/** 底部固定操作条：确认回填（主）+ 重拍（次）。 */
@Composable
private fun BottomActions(
    enabled: Boolean,
    onConfirm: () -> Unit,
    onRetake: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        PrimaryBar(
            text = "确认回填并编辑",
            onClick = onConfirm,
            modifier = Modifier.weight(1f),
            enabled = enabled
        )
        Box(
            modifier = Modifier
                .width(84.dp)
                .height(46.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(AppColor.Card)
                .border(1.dp, AppColor.Separator, RoundedCornerShape(14.dp))
                .clickable(enabled = enabled, onClick = onRetake),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "重拍",
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = if (enabled) AppColor.TextPrimary else AppColor.TextTertiary
            )
        }
    }
}

/** 储位子弹窗：按区段胶囊筛选已导入储位，并支持手动输入新储位。 */
@Composable
private fun LocationPicker(
    locations: List<LocationEntity>,
    selected: String,
    anchorTopPx: Int,
    availableBottomPx: Int,
    actionsTopPx: Int,
    onCoverActions: (Boolean) -> Unit,
    onPick: (String) -> Unit,
    onManualInput: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var zone by remember { mutableStateOf("全部") }
    var manual by remember { mutableStateOf(false) }
    var manualText by remember { mutableStateOf(selected) }

    // 当前储位可能尚未进字典（刚识别出的新储位）：作为首项列出，保证选中态可见
    val entries = remember(locations, selected) {
        if (selected.isNotBlank() && locations.none { it.locationCode == selected }) {
            listOf(
                LocationEntity(
                    locationCode = selected,
                    zone = NaturalOrder.zoneOf(selected),
                    sortKey = NaturalOrder.sortKeyOf(selected)
                )
            ) + locations
        } else {
            locations
        }
    }
    val zones = remember(entries) {
        listOf("全部") + entries.map { it.zone }.distinct().sorted()
    }
    val filtered = remember(entries, zone) {
        entries.filter { loc -> zone == "全部" || loc.zone == zone }
    }

    val listState = rememberLazyListState()
    // 打开面板时把当前储位滚到可见位置（参考图：选中项在列表首位）
    LaunchedEffect(filtered) {
        val idx = filtered.indexOfFirst { it.locationCode == selected }
        if (idx >= 0) listState.scrollToItem(idx)
    }
    // 固定部分：胶囊 30 + 6 + 分隔 5 + 底栏 40 + 上下内边距 20 ≈ 101dp（已移除搜索框）
    val fixedHeight = 101.dp
    // 可用底部到锚点的距离，再留 10dp 呼吸位
    val maxPanelHeight = with(LocalDensity.current) {
        (availableBottomPx - anchorTopPx).toDp() - 10.dp
    }
    val listSpace = (maxPanelHeight - fixedHeight).coerceAtLeast(44.dp)
    // 只显示整行，避免半行被裁切
    val maxRows = (listSpace / 44.dp).toInt().coerceIn(1, 6)
    val listHeight = (filtered.size.coerceIn(1, maxRows) * 44).dp
    // 面板底边不得越过可用底部：锚点太靠下时整体上移
    val topPx = with(LocalDensity.current) {
        minOf(
            anchorTopPx.toFloat(),
            availableBottomPx - (fixedHeight + listHeight).toPx() - 10.dp.toPx()
        ).toInt()
    }

    val shape = RoundedCornerShape(18.dp)
    // 面板真实高度（固定部分 + 列表）越过底部操作条时，通知外层淡出操作条
    val panelHeightPx = with(LocalDensity.current) { (fixedHeight + listHeight).toPx() }
    LaunchedEffect(topPx, panelHeightPx, actionsTopPx) {
        val safeTop = if (actionsTopPx == Int.MAX_VALUE) Int.MAX_VALUE else actionsTopPx
        onCoverActions(topPx + panelHeightPx > safeTop)
    }
    Column(
        modifier = modifier
            .offset { IntOffset(0, topPx) }
            .fillMaxWidth()
            .shadow(
                elevation = 18.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.12f),
                spotColor = Color.Black.copy(alpha = 0.22f)
            )
            .clip(shape)
            .background(AppColor.Card)
            .padding(horizontal = 10.dp, vertical = 10.dp)
    ) {
        // 区段胶囊
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            zones.forEach { z ->
                val active = z == zone
                Box(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(
                            if (active) AppColor.PrimaryBlue.copy(alpha = 0.14f)
                            else AppColor.Background
                        )
                        .clickable { zone = z }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = z,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active) AppColor.PrimaryBlue else AppColor.TextSecondary,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // 储位列表
        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(listHeight),
                contentAlignment = Alignment.Center
            ) {
                Text(text = "没有匹配的储位", fontSize = 12.sp, color = AppColor.TextTertiary)
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(listHeight)
            ) {
                items(filtered, key = { it.locationCode }) { loc ->
                    LocationPickerRow(
                        code = loc.locationCode,
                        count = loc.itemCount,
                        selected = loc.locationCode == selected,
                        onClick = { onPick(loc.locationCode) }
                    )
                }
            }
        }

        Spacer(Modifier.height(2.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(AppColor.Separator)
        )
        Spacer(Modifier.height(2.dp))

        // 底栏：手动输入新储位
        if (!manual) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { manual = true }
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "＋ 手动输入新储位",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = AppColor.PrimaryBlue
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicTextField(
                    value = manualText,
                    onValueChange = { manualText = it },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 13.sp, color = AppColor.TextPrimary),
                    cursorBrush = SolidColor(AppColor.Ink),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(AppColor.Background)
                        .padding(horizontal = 10.dp, vertical = 9.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "确定",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (manualText.isBlank()) AppColor.TextTertiary else AppColor.PrimaryBlue,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = manualText.isNotBlank()) { onManualInput(manualText) }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
                Text(
                    text = "取消",
                    fontSize = 13.sp,
                    color = AppColor.TextSecondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            manual = false
                            manualText = selected
                        }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
        }
    }
}

/** 子弹窗中的单个储位行：📍 + 储位号 + 已存物料数（选中打勾并高亮）。 */
@Composable
private fun LocationPickerRow(
    code: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) AppColor.PrimaryBlue.copy(alpha = 0.10f) else Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(text = "📍", fontSize = 11.sp)
            Spacer(Modifier.width(8.dp))
            Text(
                text = code,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = AppColor.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (selected) {
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "✓",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = AppColor.PrimaryBlue
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text = "已存 $count 种物料",
            fontSize = 10.sp,
            color = AppColor.TextTertiary,
            maxLines = 1
        )
    }
}
