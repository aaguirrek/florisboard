/*
 * Copyright (C) 2026 The FlorisBoard Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package dev.patrickgold.florisboard.app.settings.media

import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.ime.media.sticker.BrushStroke
import dev.patrickgold.florisboard.ime.media.sticker.SmartCutoutOutcome
import dev.patrickgold.florisboard.ime.media.sticker.StickerBrushTool
import dev.patrickgold.florisboard.ime.media.sticker.StickerCutoutEngine
import dev.patrickgold.florisboard.ime.media.sticker.StickerCutoutMode
import dev.patrickgold.florisboard.ime.media.sticker.StickerFormatUtils
import dev.patrickgold.florisboard.ime.media.sticker.StickerItem
import dev.patrickgold.florisboard.ime.media.sticker.StickerPack
import dev.patrickgold.florisboard.stickerPackStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.florisboard.lib.compose.stringRes

@Composable
fun StickerStudioScreen(
    initialSharedUris: List<Uri> = emptyList(),
    onClose: () -> Unit,
    onSharedUrisConsumed: () -> Unit = {},
) {
    val context = LocalContext.current
    val store = remember(context) { context.stickerPackStore().value }
    val libraryState by store.libraryState.collectAsState()
    val scope = rememberCoroutineScope()

    val reviewQueue = remember { mutableStateListOf<Uri>() }
    var launchedFromShare by remember { mutableStateOf(initialSharedUris.isNotEmpty()) }
    var selectedPackId by remember { mutableStateOf<String?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    var showCreatePackDialog by remember { mutableStateOf(false) }
    var renameTargetPack by remember { mutableStateOf<StickerPack?>(null) }
    var deleteTargetPack by remember { mutableStateOf<StickerPack?>(null) }
    var deleteTargetSticker by remember { mutableStateOf<Pair<String, StickerItem>?>(null) }

    val defaultPackName = stringRes(R.string.sticker_studio__new_pack)
    val savedToastTemplate = stringRes(R.string.sticker_studio__saved_toast)
    val importDoneTemplate = stringRes(R.string.sticker_studio__import_done)
    val importFailedMsg = stringRes(R.string.sticker_studio__import_failed)

    LaunchedEffect(Unit) {
        store.ensureLoaded()
    }

    LaunchedEffect(libraryState.customPacks) {
        val packs = libraryState.customPacks
        if (selectedPackId == null || packs.none { it.id == selectedPackId }) {
            selectedPackId = packs.firstOrNull()?.id
        }
    }

    LaunchedEffect(initialSharedUris) {
        if (initialSharedUris.isNotEmpty()) {
            launchedFromShare = true
            val toAdd = initialSharedUris.filter { it !in reviewQueue }
            reviewQueue.addAll(toAdd)
            onSharedUrisConsumed()
        }
    }

    val pickImagesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            val toAdd = uris.filter { it !in reviewQueue }
            reviewQueue.addAll(toAdd)
        }
    }

    val importDirectLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val targetPack = ensureOrCreateTargetPack(store, selectedPackId)
            selectedPackId = targetPack.id
            var imported = 0
            withContext(Dispatchers.IO) {
                for (uri in uris) {
                    val bytes = readUriBytesBounded(context, uri, StickerFormatUtils.MAX_IMPORT_BYTES) ?: continue
                    val name = queryDisplayName(context, uri) ?: "sticker"
                    if (store.importRawStickerBytes(targetPack.id, bytes, name) != null) {
                        imported++
                    }
                }
            }
            statusMessage = if (imported > 0) {
                importDoneTemplate.replace("{count}", imported.toString())
            } else {
                importFailedMsg
            }
        }
    }

    val importZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                val baseName = queryDisplayName(context, uri)?.substringBeforeLast('.') ?: "Pack importado"
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    store.importStickerArchiveZip(stream, defaultPackName = baseName)
                }
            }
            if (result != null) {
                selectedPackId = result.first.id
                statusMessage = importDoneTemplate.replace("{count}", result.second.toString())
            } else {
                statusMessage = importFailedMsg
            }
        }
    }

    val bg = MaterialTheme.colorScheme.background
    val onBg = MaterialTheme.colorScheme.onBackground
    val accent = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .imePadding(),
    ) {
        if (reviewQueue.isNotEmpty()) {
            val currentUri = reviewQueue.first()
            StickerCutoutEditor(
                uri = currentUri,
                queueIndex = 1,
                queueTotal = reviewQueue.size,
                customPacks = libraryState.customPacks,
                selectedPackId = selectedPackId,
                onSelectPack = { selectedPackId = it },
                onRequestCreatePack = { showCreatePackDialog = true },
                onSkip = {
                    reviewQueue.removeAt(0)
                },
                onClose = {
                    reviewQueue.clear()
                    if (launchedFromShare) onClose()
                },
                onSave = { finalBitmap, label, keywords ->
                    val targetPack = ensureOrCreateTargetPack(store, selectedPackId)
                    selectedPackId = targetPack.id
                    val saved = store.saveCustomStickerBitmap(
                        packId = targetPack.id,
                        bitmap = finalBitmap,
                        label = label,
                        keywords = keywords,
                    )
                    if (saved != null) {
                        statusMessage = savedToastTemplate.replace("{pack}", targetPack.name)
                    } else {
                        statusMessage = importFailedMsg
                    }
                    reviewQueue.removeAt(0)
                },
            )
        } else {
            // WP 8.1 Metro Library Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringRes(R.string.sticker_studio__back),
                        tint = onBg,
                    )
                }
                Text(
                    text = stringRes(R.string.sticker_studio__title).uppercase(),
                    color = onBg,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = 1.sp,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (statusMessage != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(accent.copy(alpha = 0.16f))
                        .clickable { statusMessage = null }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = statusMessage.orEmpty(),
                        color = onBg,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "×",
                        color = onBg,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            // Action strip (sharp WP 8.1 buttons)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetroActionTile(
                    text = stringRes(R.string.sticker_studio__add_images),
                    filled = true,
                    onClick = { pickImagesLauncher.launch(arrayOf("image/*")) },
                )
                MetroActionTile(
                    text = stringRes(R.string.sticker_studio__import_direct),
                    filled = false,
                    onClick = { importDirectLauncher.launch(arrayOf("image/webp", "image/gif", "image/png", "image/*")) },
                )
                MetroActionTile(
                    text = stringRes(R.string.sticker_studio__import_zip),
                    filled = false,
                    onClick = {
                        importZipLauncher.launch(
                            arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream", "*/*"),
                        )
                    },
                )
                MetroActionTile(
                    text = "+ ${stringRes(R.string.sticker_studio__new_pack)}",
                    filled = false,
                    onClick = { showCreatePackDialog = true },
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

            if (libraryState.customPacks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringRes(R.string.sticker_studio__empty_library),
                        color = muted,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                    )
                }
            } else {
                // Pack selector row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    libraryState.customPacks.forEach { pack ->
                        val isSelected = pack.id == selectedPackId
                        Column(
                            modifier = Modifier
                                .clickable { selectedPackId = pack.id }
                                .padding(vertical = 4.dp),
                        ) {
                            Text(
                                text = "${pack.icon} ${pack.name} (${pack.stickers.size})",
                                color = if (isSelected) accent else onBg,
                                fontSize = 15.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Box(
                                modifier = Modifier
                                    .width(48.dp)
                                    .height(2.dp)
                                    .background(if (isSelected) accent else Color.Transparent),
                            )
                        }
                    }
                }

                val activePack = libraryState.customPacks.firstOrNull { it.id == selectedPackId }
                    ?: libraryState.customPacks.first()

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                ) {
                    Text(
                        text = activePack.name,
                        color = muted,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    IconButton(onClick = { renameTargetPack = activePack }) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = stringRes(R.string.sticker_studio__rename),
                            tint = onBg,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = { deleteTargetPack = activePack }) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = stringRes(R.string.sticker_studio__delete),
                            tint = onBg,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                if (activePack.stickers.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringRes(R.string.sticker_studio__empty_pack),
                            color = muted,
                            fontSize = 14.sp,
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(activePack.stickers, key = { it.id }) { sticker ->
                            val file = remember(sticker.filePath) { store.resolveStickerFile(sticker) }
                            val isFav = sticker.id in libraryState.favoriteIds
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clip(RectangleShape)
                                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RectangleShape)
                                    .clickable {
                                        deleteTargetSticker = activePack.id to sticker
                                    },
                            ) {
                                CheckerboardCanvas(isDarkBg = true, modifier = Modifier.fillMaxSize())
                                if (file != null) {
                                    AsyncImage(
                                        model = file,
                                        contentDescription = sticker.label,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(4.dp),
                                    )
                                }
                                if (sticker.isAnimated) {
                                    Text(
                                        text = stringRes(R.string.sticker_studio__animated_badge),
                                        color = Color.White,
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .background(accent)
                                            .padding(horizontal = 3.dp, vertical = 1.dp),
                                    )
                                }
                                Icon(
                                    imageVector = if (isFav) Icons.Default.Star else Icons.Default.StarBorder,
                                    contentDescription = stringRes(R.string.sticker_studio__favorite),
                                    tint = if (isFav) accent else Color.White.copy(alpha = 0.7f),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .clickable {
                                            scope.launch { store.toggleFavorite(sticker.id) }
                                        }
                                        .background(Color.Black.copy(alpha = 0.45f))
                                        .padding(3.dp)
                                        .size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreatePackDialog) {
        PackNameDialog(
            title = stringRes(R.string.sticker_studio__new_pack),
            initialValue = "",
            confirmLabel = stringRes(R.string.sticker_studio__create),
            onDismiss = { showCreatePackDialog = false },
            onConfirm = { name ->
                showCreatePackDialog = false
                scope.launch {
                    val created = store.createPack(name.ifBlank { defaultPackName })
                    selectedPackId = created.id
                }
            },
        )
    }

    renameTargetPack?.let { pack ->
        PackNameDialog(
            title = stringRes(R.string.sticker_studio__rename),
            initialValue = pack.name,
            confirmLabel = stringRes(R.string.sticker_studio__save),
            onDismiss = { renameTargetPack = null },
            onConfirm = { name ->
                renameTargetPack = null
                scope.launch { store.renamePack(pack.id, name) }
            },
        )
    }

    deleteTargetPack?.let { pack ->
        MetroConfirmDialog(
            message = stringRes(R.string.sticker_studio__delete_pack_confirm).replace("{pack}", pack.name),
            confirmLabel = stringRes(R.string.sticker_studio__delete),
            onDismiss = { deleteTargetPack = null },
            onConfirm = {
                deleteTargetPack = null
                scope.launch { store.deletePack(pack.id) }
            },
        )
    }

    deleteTargetSticker?.let { (packId, sticker) ->
        MetroConfirmDialog(
            message = stringRes(R.string.sticker_studio__delete_sticker_confirm),
            confirmLabel = stringRes(R.string.sticker_studio__delete),
            onDismiss = { deleteTargetSticker = null },
            onConfirm = {
                deleteTargetSticker = null
                scope.launch { store.deleteSticker(packId, sticker.id) }
            },
        )
    }
}

@Composable
private fun StickerCutoutEditor(
    uri: Uri,
    queueIndex: Int,
    queueTotal: Int,
    customPacks: List<StickerPack>,
    selectedPackId: String?,
    onSelectPack: (String) -> Unit,
    onRequestCreatePack: () -> Unit,
    onSkip: () -> Unit,
    onClose: () -> Unit,
    onSave: suspend (Bitmap, String, List<String>) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val bg = MaterialTheme.colorScheme.background
    val onBg = MaterialTheme.colorScheme.onBackground
    val accent = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    var cutoutMode by remember(uri) { mutableStateOf(StickerCutoutMode.SOLID_BACKGROUND) }
    var brushTool by remember(uri) { mutableStateOf(StickerBrushTool.PAN_ZOOM) }
    var tolerance by remember(uri) { mutableFloatStateOf(StickerCutoutEngine.DEFAULT_TOLERANCE.toFloat()) }
    var addWhiteOutline by remember(uri) { mutableStateOf(true) }
    var brushRadiusNorm by remember(uri) { mutableFloatStateOf(0.045f) }
    var previewDarkBg by remember { mutableStateOf(true) }

    var panScale by remember(uri) { mutableFloatStateOf(1f) }
    var offsetXNorm by remember(uri) { mutableFloatStateOf(0f) }
    var offsetYNorm by remember(uri) { mutableFloatStateOf(0f) }

    val strokes = remember(uri) { mutableStateListOf<BrushStroke>() }
    var liveStrokePoints by remember(uri) { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }

    var labelText by remember(uri) { mutableStateOf("") }
    var keywordsText by remember(uri) { mutableStateOf("") }

    var sourceBitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var decodeFailed by remember(uri) { mutableStateOf(false) }
    var cropped512 by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var croppedPixels by remember(uri) { mutableStateOf<IntArray?>(null) }
    var smartMask by remember(uri) { mutableStateOf<ByteArray?>(null) }
    var computedBaseMask by remember(uri) { mutableStateOf<ByteArray?>(null) }
    var mlkitUnavailable by remember(uri) { mutableStateOf(false) }

    var previewBitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var previewImageBitmap by remember(uri) { mutableStateOf<ImageBitmap?>(null) }
    var isProcessing by remember(uri) { mutableStateOf(true) }
    var isSaving by remember(uri) { mutableStateOf(false) }

    LaunchedEffect(uri) {
        isProcessing = true
        decodeFailed = false
        val loaded = withContext(Dispatchers.IO) {
            StickerCutoutEngine.loadOrientedSampledBitmap(context, uri, maxSidePx = 1536)
        }
        sourceBitmap = loaded
        decodeFailed = (loaded == null)
        if (loaded == null) isProcessing = false
    }

    // Re-render 512x512 framed base whenever source or pan/zoom changes
    LaunchedEffect(sourceBitmap, panScale, offsetXNorm, offsetYNorm) {
        val src = sourceBitmap ?: return@LaunchedEffect
        val (bmp, px) = withContext(Dispatchers.Default) {
            val rendered = StickerCutoutEngine.renderCroppedSquare512(src, panScale, offsetXNorm, offsetYNorm)
            val arr = IntArray(StickerCutoutEngine.OUTPUT_SIZE_PX * StickerCutoutEngine.OUTPUT_SIZE_PX)
            rendered.getPixels(arr, 0, StickerCutoutEngine.OUTPUT_SIZE_PX, 0, 0, StickerCutoutEngine.OUTPUT_SIZE_PX, StickerCutoutEngine.OUTPUT_SIZE_PX)
            rendered to arr
        }
        cropped512 = bmp
        croppedPixels = px
        smartMask = null // invalidate cached AI mask when frame moves
        computedBaseMask = null
    }

    // Step 1: Compute base cutout mask only when frame, mode, or tolerance changes (NOT on every brush drag event)
    LaunchedEffect(cropped512, croppedPixels, cutoutMode, tolerance.toInt()) {
        val baseBmp = cropped512 ?: return@LaunchedEffect
        val basePx = croppedPixels ?: return@LaunchedEffect
        val size = StickerCutoutEngine.OUTPUT_SIZE_PX
        val activeMode = cutoutMode
        if (activeMode != StickerCutoutMode.FULL_MEME) {
            isProcessing = true
        }

        val nextMask: ByteArray? = when (activeMode) {
            StickerCutoutMode.SMART_AI -> {
                smartMask ?: when (val outcome = StickerCutoutEngine.computeSmartSubjectMask(baseBmp)) {
                    is SmartCutoutOutcome.Success -> {
                        smartMask = outcome.alphaMask
                        outcome.alphaMask
                    }
                    is SmartCutoutOutcome.Unavailable -> {
                        mlkitUnavailable = true
                        cutoutMode = StickerCutoutMode.SOLID_BACKGROUND
                        return@LaunchedEffect
                    }
                }
            }
            StickerCutoutMode.SOLID_BACKGROUND -> withContext(Dispatchers.Default) {
                StickerCutoutEngine.removeSolidBackgroundFromBorders(
                    pixels = basePx,
                    width = size,
                    height = size,
                    tolerance = tolerance.toInt(),
                )
            }
            StickerCutoutMode.FULL_MEME -> null
        }
        computedBaseMask = nextMask
    }

    // Step 2: Apply manual brush strokes and optional white die-cut outline on top of cached baseMask
    LaunchedEffect(
        croppedPixels,
        computedBaseMask,
        cutoutMode,
        addWhiteOutline,
        strokes.size,
        liveStrokePoints,
    ) {
        val basePx = croppedPixels ?: return@LaunchedEffect
        val size = StickerCutoutEngine.OUTPUT_SIZE_PX
        val activeMode = cutoutMode
        if (activeMode != StickerCutoutMode.FULL_MEME && computedBaseMask == null) {
            return@LaunchedEffect
        }
        isProcessing = true

        val combinedStrokes = if (liveStrokePoints.isNotEmpty() && brushTool != StickerBrushTool.PAN_ZOOM) {
            strokes.toList() + BrushStroke(
                isErase = brushTool == StickerBrushTool.ERASE,
                radiusNorm = brushRadiusNorm,
                points = liveStrokePoints,
            )
        } else {
            strokes.toList()
        }

        val baseMask = computedBaseMask
        val rendered = withContext(Dispatchers.Default) {
            val maskForStrokes = baseMask ?: if (combinedStrokes.isEmpty()) null else ByteArray(size * size) { 255.toByte() }
            val finalMask = if (maskForStrokes != null && combinedStrokes.isNotEmpty()) {
                StickerCutoutEngine.applyBrushStrokesToMask(maskForStrokes, size, size, combinedStrokes)
            } else {
                maskForStrokes
            }
            val isMeme = activeMode == StickerCutoutMode.FULL_MEME
            val outPx = StickerCutoutEngine.composeStickerPixels(
                sourcePixels = basePx,
                mask = finalMask,
                width = size,
                height = size,
                addWhiteOutline = addWhiteOutline && !isMeme,
                outlinePx = StickerCutoutEngine.DEFAULT_OUTLINE_PX,
                autoCenterAndPad = !isMeme && combinedStrokes.isEmpty(),
            )
            Bitmap.createBitmap(outPx, size, size, Bitmap.Config.ARGB_8888)
        }
        previewBitmap = rendered
        previewImageBitmap = rendered.asImageBitmap()
        isProcessing = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 16.dp),
    ) {
        // Editor top bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringRes(R.string.sticker_studio__back),
                    tint = onBg,
                )
            }
            Text(
                text = "$queueIndex / $queueTotal",
                color = onBg,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            if (queueTotal > 1) {
                MetroActionTile(
                    text = stringRes(R.string.sticker_studio__skip),
                    filled = false,
                    onClick = onSkip,
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            MetroActionTile(
                text = stringRes(R.string.sticker_studio__toggle_bg),
                filled = false,
                onClick = { previewDarkBg = !previewDarkBg },
            )
        }

        // Target pack selector strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringRes(R.string.sticker_studio__select_pack),
                color = muted,
                fontSize = 12.sp,
            )
            customPacks.forEach { pack ->
                MetroActionTile(
                    text = "${pack.icon} ${pack.name}",
                    filled = pack.id == selectedPackId,
                    onClick = { onSelectPack(pack.id) },
                )
            }
            MetroActionTile(
                text = "+ ${stringRes(R.string.sticker_studio__new_pack)}",
                filled = false,
                onClick = onRequestCreatePack,
            )
        }

        if (mlkitUnavailable) {
            Text(
                text = stringRes(R.string.sticker_studio__mlkit_unavailable),
                color = onBg,
                fontSize = 12.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .background(accent.copy(alpha = 0.2f))
                    .padding(8.dp),
            )
        }

        // Interactive 1:1 checkerboard preview
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .aspectRatio(1f)
                .border(1.5.dp, accent, RectangleShape)
                .clip(RectangleShape),
        ) {
            CheckerboardCanvas(isDarkBg = previewDarkBg, modifier = Modifier.fillMaxSize())

            key(uri, brushTool) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(uri, brushTool) {
                            if (brushTool == StickerBrushTool.PAN_ZOOM) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    panScale = (panScale * zoom).coerceIn(0.5f, 4f)
                                    offsetXNorm = (offsetXNorm + pan.x / size.width.coerceAtLeast(1)).coerceIn(-0.8f, 0.8f)
                                    offsetYNorm = (offsetYNorm + pan.y / size.height.coerceAtLeast(1)).coerceIn(-0.8f, 0.8f)
                                }
                            } else {
                                val currentPts = mutableListOf<Pair<Float, Float>>()
                                detectDragGestures(
                                    onDragStart = { start ->
                                        currentPts.clear()
                                        val nx = (start.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        val ny = (start.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        currentPts.add(nx to ny)
                                        liveStrokePoints = currentPts.toList()
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val nx = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        val ny = (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        currentPts.add(nx to ny)
                                        liveStrokePoints = currentPts.toList()
                                    },
                                    onDragEnd = {
                                        if (currentPts.isNotEmpty()) {
                                            strokes.add(
                                                BrushStroke(
                                                    isErase = brushTool == StickerBrushTool.ERASE,
                                                    radiusNorm = brushRadiusNorm,
                                                    points = currentPts.toList(),
                                                ),
                                            )
                                        }
                                        liveStrokePoints = emptyList()
                                    },
                                    onDragCancel = {
                                        liveStrokePoints = emptyList()
                                    },
                                )
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    previewImageBitmap?.let { bmp ->
                        Image(
                            bitmap = bmp,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    if (isProcessing) {
                        Text(
                            text = stringRes(R.string.sticker_studio__processing),
                            color = Color.White,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .background(Color.Black.copy(alpha = 0.65f))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    } else if (decodeFailed) {
                        Text(
                            text = stringRes(R.string.sticker_studio__import_failed),
                            color = Color.White,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .background(Color.Black.copy(alpha = 0.78f))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }

        // 3 Cutout mode selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MetroActionTile(
                text = stringRes(R.string.sticker_studio__mode_smart_ai),
                filled = cutoutMode == StickerCutoutMode.SMART_AI,
                onClick = {
                    mlkitUnavailable = false
                    cutoutMode = StickerCutoutMode.SMART_AI
                },
            )
            MetroActionTile(
                text = stringRes(R.string.sticker_studio__mode_solid_bg),
                filled = cutoutMode == StickerCutoutMode.SOLID_BACKGROUND,
                onClick = { cutoutMode = StickerCutoutMode.SOLID_BACKGROUND },
            )
            MetroActionTile(
                text = stringRes(R.string.sticker_studio__mode_full_meme),
                filled = cutoutMode == StickerCutoutMode.FULL_MEME,
                onClick = { cutoutMode = StickerCutoutMode.FULL_MEME },
            )
        }

        // Context controls for solid background & white outline
        if (cutoutMode == StickerCutoutMode.SOLID_BACKGROUND) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) {
                Text(
                    text = "${stringRes(R.string.sticker_studio__tolerance)}: ${tolerance.toInt()}",
                    color = onBg,
                    fontSize = 13.sp,
                )
                Slider(
                    value = tolerance,
                    onValueChange = { tolerance = it },
                    valueRange = 5f..80f,
                    colors = SliderDefaults.colors(
                        thumbColor = accent,
                        activeTrackColor = accent,
                    ),
                )
            }
        }

        // Tools row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (cutoutMode != StickerCutoutMode.FULL_MEME) {
                MetroActionTile(
                    text = stringRes(R.string.sticker_studio__white_outline),
                    filled = addWhiteOutline,
                    onClick = { addWhiteOutline = !addWhiteOutline },
                )
            }
            MetroActionTile(
                text = stringRes(R.string.sticker_studio__tool_pan_zoom),
                filled = brushTool == StickerBrushTool.PAN_ZOOM,
                onClick = { brushTool = StickerBrushTool.PAN_ZOOM },
            )
            MetroActionTile(
                text = stringRes(R.string.sticker_studio__tool_erase),
                filled = brushTool == StickerBrushTool.ERASE,
                onClick = { brushTool = StickerBrushTool.ERASE },
            )
            MetroActionTile(
                text = stringRes(R.string.sticker_studio__tool_restore),
                filled = brushTool == StickerBrushTool.RESTORE,
                onClick = { brushTool = StickerBrushTool.RESTORE },
            )
            if (strokes.isNotEmpty()) {
                IconButton(onClick = { strokes.removeAt(strokes.lastIndex) }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Undo,
                        contentDescription = stringRes(R.string.sticker_studio__tool_undo),
                        tint = onBg,
                    )
                }
            }
            if (panScale != 1f || offsetXNorm != 0f || offsetYNorm != 0f) {
                MetroActionTile(
                    text = stringRes(R.string.sticker_studio__reset_view),
                    filled = false,
                    onClick = {
                        panScale = 1f
                        offsetXNorm = 0f
                        offsetYNorm = 0f
                    },
                )
            }
        }

        if (brushTool == StickerBrushTool.ERASE || brushTool == StickerBrushTool.RESTORE) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) {
                Text(
                    text = "${stringRes(R.string.sticker_studio__brush_size)}: ${(brushRadiusNorm * 100).toInt()}%",
                    color = onBg,
                    fontSize = 13.sp,
                )
                Slider(
                    value = brushRadiusNorm,
                    onValueChange = { brushRadiusNorm = it },
                    valueRange = 0.015f..0.12f,
                    colors = SliderDefaults.colors(
                        thumbColor = accent,
                        activeTrackColor = accent,
                    ),
                )
            }
        }

        // Optional WP 8.1 bottom-line text fields for label & keywords
        MetroUnderlineTextField(
            value = labelText,
            onValueChange = { labelText = it },
            placeholder = stringRes(R.string.sticker_studio__label_hint),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        )
        MetroUnderlineTextField(
            value = keywordsText,
            onValueChange = { keywordsText = it },
            placeholder = stringRes(R.string.sticker_studio__keywords_hint),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Primary save CTA
        val saveLabel = if (queueTotal > 1) {
            stringRes(R.string.sticker_studio__save_and_next)
        } else {
            stringRes(R.string.sticker_studio__save_sticker)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .background(if (isSaving || previewBitmap == null) accent.copy(alpha = 0.45f) else accent)
                .clickable(enabled = !isSaving && !isProcessing && previewBitmap != null) {
                    val bmp = previewBitmap ?: return@clickable
                    val keywords = keywordsText
                        .split(',')
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                    isSaving = true
                    scope.launch {
                        onSave(bmp, labelText, keywords)
                        isSaving = false
                    }
                }
                .padding(vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = saveLabel.uppercase(),
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp,
            )
        }
    }
}

@Composable
private fun MetroActionTile(
    text: String,
    filled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    val onBg = MaterialTheme.colorScheme.onBackground
    val outline = MaterialTheme.colorScheme.outline
    Box(
        modifier = modifier
            .clip(RectangleShape)
            .background(if (filled) accent else Color.Transparent)
            .border(1.dp, if (filled) accent else outline, RectangleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (filled) Color.White else onBg,
            fontSize = 13.sp,
            fontWeight = if (filled) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

@Composable
private fun MetroUnderlineTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val onBg = MaterialTheme.colorScheme.onBackground
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val accent = MaterialTheme.colorScheme.primary
    Column(modifier = modifier) {
        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            if (value.isEmpty()) {
                Text(text = placeholder, color = muted, fontSize = 14.sp)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(color = onBg, fontSize = 14.sp),
                cursorBrush = SolidColor(accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        HorizontalDivider(color = accent.copy(alpha = 0.65f), thickness = 1.dp)
    }
}

@Composable
private fun CheckerboardCanvas(
    isDarkBg: Boolean,
    modifier: Modifier = Modifier,
) {
    val c1 = if (isDarkBg) Color(0xFF1A1A1A) else Color(0xFFEEEEEE)
    val c2 = if (isDarkBg) Color(0xFF2B2B2B) else Color(0xFFCCCCCC)
    Canvas(modifier = modifier) {
        val cell = 14.dp.toPx()
        val cols = (size.width / cell).toInt() + 1
        val rows = (size.height / cell).toInt() + 1
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                drawRect(
                    color = if ((r + c) % 2 == 0) c1 else c2,
                    topLeft = Offset(c * cell, r * cell),
                    size = Size(cell, cell),
                )
            }
        }
    }
}

@Composable
private fun PackNameDialog(
    title: String,
    initialValue: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember(initialValue) { mutableStateOf(initialValue) }
    val bg = MaterialTheme.colorScheme.background
    val onBg = MaterialTheme.colorScheme.onBackground
    val accent = MaterialTheme.colorScheme.primary
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(bg)
                .border(1.5.dp, accent, RectangleShape)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(text = title, color = onBg, fontSize = 18.sp, fontWeight = FontWeight.Light)
            MetroUnderlineTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = stringRes(R.string.sticker_studio__pack_name_hint),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
                MetroActionTile(
                    text = stringRes(R.string.sticker_studio__cancel),
                    filled = false,
                    onClick = onDismiss,
                )
                MetroActionTile(
                    text = confirmLabel,
                    filled = true,
                    onClick = { onConfirm(text) },
                )
            }
        }
    }
}

@Composable
private fun MetroConfirmDialog(
    message: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val bg = MaterialTheme.colorScheme.background
    val onBg = MaterialTheme.colorScheme.onBackground
    val accent = MaterialTheme.colorScheme.primary
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(bg)
                .border(1.5.dp, accent, RectangleShape)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(text = message, color = onBg, fontSize = 15.sp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            ) {
                MetroActionTile(
                    text = stringRes(R.string.sticker_studio__cancel),
                    filled = false,
                    onClick = onDismiss,
                )
                MetroActionTile(
                    text = confirmLabel,
                    filled = true,
                    onClick = onConfirm,
                )
            }
        }
    }
}

private suspend fun ensureOrCreateTargetPack(
    store: dev.patrickgold.florisboard.ime.media.sticker.StickerPackStore,
    selectedPackId: String?,
): StickerPack {
    store.ensureLoaded()
    val packs = store.libraryState.value.customPacks
    if (selectedPackId != null) {
        packs.firstOrNull { it.id == selectedPackId }?.let { return it }
    }
    return packs.firstOrNull() ?: store.createPack("Mis stickers")
}

private fun queryDisplayName(context: android.content.Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()
}

private fun readUriBytesBounded(context: android.content.Context, uri: Uri, maxBytes: Int): ByteArray? {
    return runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val buf = ByteArray(8192)
            val out = java.io.ByteArrayOutputStream()
            var total = 0
            while (true) {
                val read = input.read(buf)
                if (read == -1) break
                total += read
                if (total > maxBytes) return null
                out.write(buf, 0, read)
            }
            out.toByteArray()
        }
    }.getOrNull()
}
