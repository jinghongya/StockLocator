package com.cw.stocklocator.ui

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.cw.stocklocator.data.db.MaterialEntity
import com.cw.stocklocator.ui.camera.CameraSheet
import com.cw.stocklocator.ui.edit.MaterialEditScreen
import com.cw.stocklocator.ui.edit.DuplicateDialog
import com.cw.stocklocator.ui.home.HomeScreen
import com.cw.stocklocator.ui.importsheet.ImportSheet
import com.cw.stocklocator.ui.settings.SettingsScreen
import com.cw.stocklocator.ui.theme.AppColor
import java.io.File

private fun shareExport(context: Context, file: File, title: String = "分享自建物料表") {
    val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, file.name)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, title))
}

@Composable
fun AppRoot(vm: AppViewModel) {
    val context = LocalContext.current
    val repoState by vm.repoState.collectAsState()
    val settings by vm.settings.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    var settingsOpen by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<MaterialEntity?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            vm.openImportUri(uri)
        }
    }

    // 全应用唯一提示通道：vm.toast → 顶部黑胶囊
    LaunchedEffect(vm.toast) {
        val msg = vm.toast
        if (msg != null) {
            snackbar.showSnackbar(msg)
            vm.clearToast()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(AppColor.Background)) {
        Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
            HomeScreen(
                vm = vm,
                repoState = repoState,
                settingsAutoFocus = settings.autoFocusKeyboard,
                haptics = settings.haptics,
                onOpenSettings = { settingsOpen = true },
                onPickFile = {
                    runCatching {
                        picker.launch(
                            arrayOf(
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                "text/csv",
                                "text/comma-separated-values",
                                "application/vnd.ms-excel",
                                "application/octet-stream"
                            )
                        )
                    }.onFailure { vm.showToast("当前设备没有可用的文件选择器") }
                },
                onExport = {
                    vm.exportSelfBuilt { file ->
                        runCatching { shareExport(context, file) }
                            .onFailure { vm.showToast("导出失败：${it.message}") }
                    }
                },
                onRequestDelete = { pendingDelete = it }
            )
        }
        if (settingsOpen) {
            SettingsScreen(
                vm = vm,
                settings = settings,
                totalMaterials = repoState.materials.size,
                onImport = {
                    settingsOpen = false
                    runCatching {
                        picker.launch(
                            arrayOf(
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                "text/csv",
                                "application/octet-stream"
                            )
                        )
                    }
                },
                onExport = {
                    vm.exportSelfBuilt { file ->
                        runCatching { shareExport(context, file) }
                            .onFailure { vm.showToast("导出失败：${it.message}") }
                    }
                },
                onExportAll = {
                    vm.exportAll { file ->
                        runCatching { shareExport(context, file, "分享全部物料表") }
                            .onFailure { vm.showToast("导出失败：${it.message}") }
                    }
                },
                onClose = { settingsOpen = false }
            )
        }

        // 新增 / 编辑页、冲突弹窗、导入页、相机页都必须排在 SnackbarHost 之前，
        // 否则会盖住提示：保存成功、校验失败（编码不能为空）等反馈都在这些页面之上弹出。
        if (vm.editOpen) {
            MaterialEditScreen(
                vm = vm,
                suggestions = vm.locationSuggestions(),
                onDismiss = vm::closeEdit
            )
        }

        if (vm.conflictCode != null) {
            DuplicateDialog(vm)
        }

        if (vm.importState.stage != ImportStage.IDLE) {
            ImportSheet(vm)
        }
        if (vm.cameraOpen) {
            CameraSheet(vm = vm)
        }

        // 最后一层：提示永远盖在所有页面之上（长按复制、新增保存、校验失败共用）
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 10.dp, start = 20.dp, end = 20.dp),
            snackbar = { data ->
                // 自绘黑胶囊：M3 默认 Snackbar 的正文走 AppTypography.bodyMedium，
                // 该样式里写死了 color = TextPrimary，优先级高于 contentColor，
                // 落在深色容器上就成了「黑底黑字」；这里显式指定白字
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .background(AppColor.Ink, RoundedCornerShape(14.dp))
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = data.visuals.message,
                            color = AppColor.OnInk,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        )
    }

    val target = pendingDelete
    if (target != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除物料", fontSize = 16.sp) },
            text = {
                // 名称为空时不要留出多余空格：(code) 或 (code name)
                Text(
                    text = "确认删除「${target.code}${if (target.name.isBlank()) "" else " " + target.name}」？删除后无法撤销。",
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.delete(target)
                        pendingDelete = null
                    }
                ) { Text("删除", color = AppColor.DangerRed) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("取消") }
            }
        )
    }
}
