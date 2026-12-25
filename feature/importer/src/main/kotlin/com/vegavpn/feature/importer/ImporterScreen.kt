package com.vegavpn.feature.importer

import android.Manifest
import android.content.ClipDescription
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dokar.sonner.ToastType
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.vegavpn.core.designsystem.EngineBadge
import com.vegavpn.core.designsystem.LocalVegaColors
import com.vegavpn.core.designsystem.LocalVegaToaster
import com.vegavpn.core.designsystem.LtrIsolated
import com.vegavpn.core.designsystem.R as DsR
import com.vegavpn.core.designsystem.TitaniumCard
import com.vegavpn.core.designsystem.VegaColors
import com.vegavpn.core.designsystem.VegaIcons
import com.vegavpn.core.designsystem.VegaPrimaryButton
import com.vegavpn.core.designsystem.VegaScreenScaffold
import com.vegavpn.core.designsystem.VegaSecondaryButton
import com.vegavpn.core.designsystem.VegaSectionHeader
import com.vegavpn.core.designsystem.VegaSpinner
import com.vegavpn.core.designsystem.VegaStateBanner
import com.vegavpn.core.designsystem.VegaTextField
import com.vegavpn.core.designsystem.VegaTokens
import com.vegavpn.core.designsystem.readTextFromClipboard
import com.vegavpn.core.designsystem.showVegaToast
import com.vegavpn.core.model.ImportItemResult
import com.vegavpn.core.model.ImportReport
import com.vegavpn.core.parser.ImportAndSubscriptionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

@HiltViewModel
class ImporterViewModel @Inject constructor(
    private val manager: ImportAndSubscriptionManager,
) : ViewModel() {
    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _report = MutableStateFlow<ImportReport?>(null)
    val report: StateFlow<ImportReport?> = _report.asStateFlow()

    fun importText(text: String, sourceLabel: String = "manual") {
        if (text.isBlank() || _isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            _report.value = manager.importText(text, sourceLabel)
            _isBusy.value = false
        }
    }

    fun importSubscription(name: String, url: String) {
        if (url.isBlank() || _isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            val (_, rep) = manager.addAndRefreshSubscription(name, url)
            _report.value = rep
            _isBusy.value = false
        }
    }

    fun importFromUri(context: android.content.Context, uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            val name = uri.lastPathSegment ?: "file"
            val result = withContext(Dispatchers.IO) {
                val lower = name.lowercase()
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    if (lower.endsWith(".zip")) manager.importZip(stream, name)
                    else manager.importText(stream.bufferedReader().readText(), name)
                }
            }
            _report.value = result
            _isBusy.value = false
        }
    }

    fun importFolder(context: android.content.Context, treeUri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            val aggregated = withContext(Dispatchers.IO) {
                val docId = DocumentsContract.getTreeDocumentId(treeUri)
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
                val items = mutableListOf<ImportItemResult>()
                var total = 0; var imp = 0; var dup = 0; var fail = 0; var warn = 0
                context.contentResolver.query(
                    childrenUri,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE,
                    ),
                    null, null, null,
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val cId = cursor.getString(0) ?: continue
                        val cName = cursor.getString(1) ?: "config"
                        val cMime = cursor.getString(2) ?: ""
                        if (cMime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                        val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, cId)
                        val lower = cName.lowercase()
                        if (!lower.endsWith(".ovpn") && !lower.endsWith(".conf") && !lower.endsWith(".json") &&
                            !lower.endsWith(".yaml") && !lower.endsWith(".yml") && !lower.endsWith(".txt") &&
                            !lower.endsWith(".zip")
                        ) continue
                        val rep = context.contentResolver.openInputStream(childUri)?.use { s ->
                            if (lower.endsWith(".zip")) manager.importZip(s, cName)
                            else manager.importText(s.bufferedReader().readText(), cName)
                        } ?: continue
                        total += rep.totalFound; imp += rep.importedCount; dup += rep.duplicateCount
                        fail += rep.failedCount; warn += rep.warningCount
                        items.addAll(rep.items)
                    }
                }
                ImportReport(total, imp, 0, dup, fail, warn, items, 0L)
            }
            _report.value = aggregated
            _isBusy.value = false
        }
    }

    fun decodeQrImage(context: android.content.Context, uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            val decoded = withContext(Dispatchers.Default) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { s ->
                        val bmp = BitmapFactory.decodeStream(s) ?: return@use null
                        val pixels = IntArray(bmp.width * bmp.height)
                        bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                        val src = RGBLuminanceSource(bmp.width, bmp.height, pixels)
                        MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(src))).text
                    }
                }.getOrNull()
            }
            _isBusy.value = false
            if (!decoded.isNullOrBlank()) {
                importText(decoded, "qr-gallery")
            } else {
                _report.value = ImportReport(1, 0, 0, 0, 1, 0, listOf(ImportItemResult("qr-gallery", ImportItemResult.Status.FAILED, message = "No readable QR code found in image")), 0L)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ImporterScreen(
    onImportSuccess: () -> Unit = {},
    viewModel: ImporterViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val toaster = LocalVegaToaster.current
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val report by viewModel.report.collectAsStateWithLifecycle()
    val clipboardEmptyMsg = stringResource(DsR.string.toast_clipboard_empty)
    val importedToastFmt = stringResource(DsR.string.import_success_toast)

    LaunchedEffect(report) {
        val rep = report ?: return@LaunchedEffect
        val added = rep.importedCount + rep.updatedCount
        if (added > 0) {
            toaster?.showVegaToast(importedToastFmt.format(added), ToastType.Success)
            kotlinx.coroutines.delay(550L)
            onImportSuccess()
        } else if (rep.failedCount > 0) {
            toaster?.showVegaToast(rep.items.firstOrNull()?.message ?: "Import failed", ToastType.Error)
        }
    }

    var rawInput by remember { mutableStateOf("") }
    var subName by remember { mutableStateOf("") }
    var subUrl by remember { mutableStateOf("") }
    var showCameraQr by remember { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importFromUri(context, uri)
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.importFolder(context, uri)
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) viewModel.decodeQrImage(context, uri)
    }
    val camPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) showCameraQr = true
    }

    val dropTarget = remember {
        object : DragAndDropTarget {
            override fun onDrop(event: DragAndDropEvent): Boolean {
                val clip = event.toAndroidDragEvent().clipData ?: return false
                val text = (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).coerceToText(context)?.toString() }.joinToString("\n")
                if (text.isNotBlank()) {
                    rawInput = text
                    viewModel.importText(text, "drag-and-drop")
                    return true
                }
                return false
            }
        }
    }

    VegaScreenScaffold {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .dragAndDropTarget(
                shouldStartDragAndDrop = { event ->
                    event.mimeTypes().any { it.startsWith("text/") || it == ClipDescription.MIMETYPE_TEXT_PLAIN }
                },
                target = dropTarget,
            )
            .verticalScroll(rememberScrollState())
            .padding(horizontal = VegaTokens.SpaceLg, vertical = VegaTokens.SpaceMd),
        verticalArrangement = Arrangement.spacedBy(VegaTokens.SpaceMd),
    ) {
        VegaSectionHeader(title = stringResource(DsR.string.import_title), icon = VegaIcons.Upload)
        Text(
            stringResource(DsR.string.import_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VegaSecondaryButton(
                text = stringResource(DsR.string.import_paste),
                icon = VegaIcons.Clipboard,
                onClick = {
                    val clip = readTextFromClipboard(context)
                    if (clip.isNotBlank()) {
                        rawInput = clip
                        viewModel.importText(clip, "clipboard")
                    } else {
                        toaster?.showVegaToast(clipboardEmptyMsg, ToastType.Warning)
                    }
                },
                modifier = Modifier.weight(1f),
            )
            VegaSecondaryButton(
                text = stringResource(DsR.string.import_file_zip),
                icon = VegaIcons.Archive,
                onClick = { filePicker.launch(arrayOf("*/*")) },
                modifier = Modifier.weight(1f),
            )
            VegaSecondaryButton(
                text = stringResource(DsR.string.import_qr),
                icon = VegaIcons.QrCode,
                onClick = {
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                        showCameraQr = !showCameraQr
                    } else {
                        camPermLauncher.launch(Manifest.permission.CAMERA)
                    }
                },
                modifier = Modifier.weight(1f),
            )
        }
        VegaSecondaryButton(
            text = stringResource(DsR.string.import_folder),
            icon = VegaIcons.Folder,
            onClick = { folderPicker.launch(null) },
            modifier = Modifier.fillMaxWidth(),
        )

        if (showCameraQr) {
            TitaniumCard(modifier = Modifier.fillMaxWidth()) {
                OfflineQrCameraPreview(
                    onQrDetected = { text ->
                        showCameraQr = false
                        viewModel.importText(text, "qr-camera")
                    },
                    modifier = Modifier.fillMaxWidth().height(220.dp),
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VegaSecondaryButton(text = stringResource(DsR.string.import_scan_gallery), onClick = { imagePicker.launch("image/*") })
                    VegaSecondaryButton(text = stringResource(DsR.string.import_close_camera), onClick = { showCameraQr = false })
                }
            }
        }

        TitaniumCard(modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(DsR.string.import_raw_title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(stringResource(DsR.string.import_drop_hint), style = MaterialTheme.typography.labelSmall, color = LocalVegaColors.current.textMuted)
            Spacer(Modifier.height(8.dp))
            LtrIsolated {
                VegaTextField(
                    value = rawInput,
                    onValueChange = { rawInput = it },
                    placeholder = stringResource(DsR.string.import_raw_hint),
                    singleLine = false,
                    minLines = 4,
                    maxLines = 8,
                    monospace = true,
                )
            }
            Spacer(Modifier.height(10.dp))
            VegaPrimaryButton(
                text = stringResource(DsR.string.import_submit),
                icon = VegaIcons.Upload,
                enabled = !isBusy && rawInput.isNotBlank(),
                onClick = { viewModel.importText(rawInput, "text-input") },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        TitaniumCard(modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(DsR.string.import_sub_title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            VegaTextField(value = subName, onValueChange = { subName = it }, label = stringResource(DsR.string.import_sub_label), singleLine = true)
            Spacer(Modifier.height(6.dp))
            LtrIsolated {
                VegaTextField(value = subUrl, onValueChange = { subUrl = it }, label = stringResource(DsR.string.import_sub_url), singleLine = true, monospace = true)
            }
            Spacer(Modifier.height(10.dp))
            VegaSecondaryButton(
                text = stringResource(if (isBusy) DsR.string.import_busy else DsR.string.import_sub_submit),
                icon = VegaIcons.CloudSync,
                enabled = !isBusy && subUrl.startsWith("http"),
                onClick = { viewModel.importSubscription(subName, subUrl) },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (isBusy) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VegaSpinner()
                Text(stringResource(DsR.string.import_busy))
            }
        }

        report?.let { rep ->
            TitaniumCard(
                modifier = Modifier.fillMaxWidth(),
                accentBorder = if (rep.failedCount > 0 && rep.importedCount == 0) VegaColors.CrimsonAlert else VegaColors.EmeraldPulse.copy(alpha = 0.5f),
            ) {
                Text(stringResource(DsR.string.import_report_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(DsR.string.import_report_summary, rep.totalFound, rep.importedCount, rep.duplicateCount, rep.failedCount, rep.durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = VegaColors.EmeraldGlow,
                )
                Spacer(Modifier.height(8.dp))
                rep.items.take(25).forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.serverName ?: item.sourceLabel, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                            Text(
                                item.message,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (item.status == ImportItemResult.Status.FAILED) VegaColors.CrimsonAlert else LocalVegaColors.current.textMuted,
                            )
                        }
                        item.engineId?.let { EngineBadge(it) }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
    }
}

/**
 * 100% offline CameraX + ZXing QR Scanner (zero Google Play Services).
 */
@Composable
private fun OfflineQrCameraPreview(
    onQrDetected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    val reader = remember { MultiFormatReader() }
    val handled = remember { AtomicBoolean(false) }

    DisposableEffect(Unit) { onDispose { executor.shutdown() } }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val previewView = PreviewView(ctx)
            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
            cameraProviderFuture.addListener({
                val provider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                val analysis = ImageAnalysis.Builder()
                    .setTargetResolution(Size(640, 480))
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(executor) { image ->
                    try {
                        if (handled.get()) return@setAnalyzer
                        val plane = image.planes[0]
                        val buf = plane.buffer
                        val bytes = ByteArray(buf.remaining())
                        buf.get(bytes)
                        val src = PlanarYUVLuminanceSource(bytes, image.width, image.height, 0, 0, image.width, image.height, false)
                        val text = runCatching { reader.decodeWithState(BinaryBitmap(HybridBinarizer(src))).text }.getOrNull()
                        if (!text.isNullOrBlank() && handled.compareAndSet(false, true)) {
                            ContextCompat.getMainExecutor(ctx).execute { onQrDetected(text) }
                        }
                    } finally {
                        reader.reset()
                        image.close()
                    }
                }
                runCatching {
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        },
    )
}
