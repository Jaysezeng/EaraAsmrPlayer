package com.asmr.player.ui.common

import com.asmr.player.i18n.appString
import com.asmr.player.R

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ImageNotSupported
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.asmr.player.AsmrApp
import com.asmr.player.ui.theme.AsmrTheme
import com.asmr.player.util.MessageManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

internal const val IMAGE_PREVIEW_DIALOG_TAG = "image_preview_dialog"
internal const val IMAGE_PREVIEW_CLOSE_TAG = "image_preview_close"
internal const val IMAGE_PREVIEW_PAGER_TAG = "image_preview_pager"
internal const val IMAGE_PREVIEW_VERTICAL_LIST_TAG = "image_preview_vertical_list"
internal const val IMAGE_PREVIEW_COUNT_TAG = "image_preview_count"
internal const val IMAGE_PREVIEW_PREV_TAG = "image_preview_prev"
internal const val IMAGE_PREVIEW_NEXT_TAG = "image_preview_next"
internal const val IMAGE_PREVIEW_OPEN_EXTERNAL_TAG = "image_preview_open_external"
internal const val IMAGE_PREVIEW_SAVE_TO_GALLERY_TAG = "image_preview_save_to_gallery"
internal const val IMAGE_PREVIEW_READING_MODE_TAG = "image_preview_reading_mode"
internal const val IMAGE_PREVIEW_SLIDER_TAG = "image_preview_slider"
internal val ImagePreviewOverlayColor = Color(0xFF202124)

private const val IMAGE_PREVIEW_PREFS_NAME = "eara_image_preview_prefs"
private const val IMAGE_PREVIEW_PREF_READING_MODE = "reading_mode"

internal enum class ImagePreviewReadingMode(val label: String) {
    HorizontalLtr("左右翻页"),
    HorizontalRtl("日漫右翻"),
    VerticalScroll("上下滚动");

    fun next(): ImagePreviewReadingMode = when (this) {
        HorizontalLtr -> HorizontalRtl
        HorizontalRtl -> VerticalScroll
        VerticalScroll -> HorizontalLtr
    }

    val isHorizontal: Boolean
        get() = this == HorizontalLtr || this == HorizontalRtl
}

internal enum class ImagePreviewTapAction {
    PreviousPage,
    NextPage,
    ToggleHud
}

internal fun resolveImagePreviewTapAction(
    tapXFraction: Float,
    readingMode: ImagePreviewReadingMode,
    canNavigate: Boolean
): ImagePreviewTapAction {
    if (!canNavigate || readingMode == ImagePreviewReadingMode.VerticalScroll) {
        return ImagePreviewTapAction.ToggleHud
    }
    val x = tapXFraction.coerceIn(0f, 1f)
    return when {
        x < 0.26f -> if (readingMode == ImagePreviewReadingMode.HorizontalRtl) {
            ImagePreviewTapAction.NextPage
        } else {
            ImagePreviewTapAction.PreviousPage
        }
        x > 0.74f -> if (readingMode == ImagePreviewReadingMode.HorizontalRtl) {
            ImagePreviewTapAction.PreviousPage
        } else {
            ImagePreviewTapAction.NextPage
        }
        else -> ImagePreviewTapAction.ToggleHud
    }
}

internal fun clampImagePreviewOffset(
    offset: Offset,
    scale: Float,
    containerWidth: Float,
    containerHeight: Float
): Offset {
    if (scale <= 1.01f) return Offset.Zero
    val maxX = ((containerWidth * (scale - 1f)) / 2f).coerceAtLeast(0f)
    val maxY = ((containerHeight * (scale - 1f)) / 2f).coerceAtLeast(0f)
    return Offset(
        x = offset.x.coerceIn(-maxX, maxX),
        y = offset.y.coerceIn(-maxY, maxY)
    )
}

private fun loadSavedReadingMode(context: Context): ImagePreviewReadingMode {
    val savedName = runCatching {
        context.getSharedPreferences(IMAGE_PREVIEW_PREFS_NAME, Context.MODE_PRIVATE)
            .getString(IMAGE_PREVIEW_PREF_READING_MODE, null)
    }.getOrNull()
    return ImagePreviewReadingMode.entries.firstOrNull { it.name == savedName }
        ?: ImagePreviewReadingMode.HorizontalLtr
}

private fun persistReadingMode(context: Context, mode: ImagePreviewReadingMode) {
    runCatching {
        context.getSharedPreferences(IMAGE_PREVIEW_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(IMAGE_PREVIEW_PREF_READING_MODE, mode.name)
            .apply()
    }
}

internal fun resetSavedImagePreviewReadingMode(context: Context) {
    runCatching {
        context.getSharedPreferences(IMAGE_PREVIEW_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(IMAGE_PREVIEW_PREF_READING_MODE)
            .apply()
    }
}

internal data class ImagePreviewLayoutSpec(
    val imageViewportPaddingDp: Int = 6,
    val toolbarVerticalPaddingDp: Int = 8,
    val footerVerticalPaddingDp: Int = 8
)

internal val DefaultImagePreviewLayoutSpec = ImagePreviewLayoutSpec()

@Suppress("DEPRECATION")
private fun Window.applyImagePreviewSystemBarStyle() {
    val overlayColor = ImagePreviewOverlayColor.toArgb()
    setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
    setBackgroundDrawable(ColorDrawable(overlayColor))
    decorView.setBackgroundColor(overlayColor)
    statusBarColor = overlayColor
    navigationBarColor = overlayColor
    WindowCompat.setDecorFitsSystemWindows(this, false)
    WindowCompat.getInsetsController(this, decorView).apply {
        isAppearanceLightStatusBars = false
        isAppearanceLightNavigationBars = false
    }
}

internal data class ImagePreviewItem(
    val key: String,
    val title: String,
    val imageModel: Any? = null,
    val openPathOrUrl: String,
    val aspectRatio: Float? = null,
    val prepareImage: (suspend () -> ImagePreviewPreparedItem?)? = null
)

internal data class ImagePreviewPreparedItem(
    val imageModel: Any,
    val openPathOrUrl: String
)

internal data class ImagePreviewRequest(
    val items: List<ImagePreviewItem>,
    val initialIndex: Int = 0
)

internal fun ImagePreviewRequest.normalized(): ImagePreviewRequest? {
    val normalizedItems = items.filter { item ->
        item.key.isNotBlank() && item.openPathOrUrl.isNotBlank()
    }
    if (normalizedItems.isEmpty()) return null
    val index = initialIndex.coerceIn(0, normalizedItems.lastIndex)
    return copy(items = normalizedItems, initialIndex = index)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ImagePreviewDialog(
    request: ImagePreviewRequest,
    messageManager: MessageManager,
    onDismiss: () -> Unit,
    pageContent: (@Composable (
        item: ImagePreviewItem,
        state: ImagePreviewTransformState,
        onStateChange: (ImagePreviewTransformState) -> Unit
    ) -> Unit)? = null
) {
    val normalizedRequest = remember(request) { request.normalized() } ?: return
    val items = normalizedRequest.items
    val context = LocalContext.current
    val layoutSpec = DefaultImagePreviewLayoutSpec
    val scope = rememberCoroutineScope()
    val actionColors = IconButtonDefaults.iconButtonColors(
        containerColor = Color.White.copy(alpha = 0.10f),
        contentColor = Color.White,
        disabledContainerColor = Color.White.copy(alpha = 0.05f),
        disabledContentColor = Color.White.copy(alpha = 0.38f)
    )
    val canNavigate = items.size > 1
    var readingMode by remember(context, canNavigate) {
        mutableStateOf(
            if (canNavigate) loadSavedReadingMode(context) else ImagePreviewReadingMode.HorizontalLtr
        )
    }
    var hudVisible by remember(normalizedRequest) { mutableStateOf(true) }

    val pagerState = rememberPagerState(
        initialPage = normalizedRequest.initialIndex,
        pageCount = { items.size }
    )
    val verticalListState = rememberLazyListState(
        initialFirstVisibleItemIndex = normalizedRequest.initialIndex
    )
    val verticalCurrentIndex by remember(verticalListState, items.size) {
        derivedStateOf {
            val layoutInfo = verticalListState.layoutInfo
            val visible = layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) {
                verticalListState.firstVisibleItemIndex.coerceIn(0, items.lastIndex)
            } else {
                val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
                visible.minByOrNull { itemInfo ->
                    abs((itemInfo.offset + itemInfo.size / 2) - viewportCenter)
                }?.index?.coerceIn(0, items.lastIndex)
                    ?: verticalListState.firstVisibleItemIndex.coerceIn(0, items.lastIndex)
            }
        }
    }
    val activePageIndex = if (readingMode == ImagePreviewReadingMode.VerticalScroll) {
        verticalCurrentIndex
    } else {
        pagerState.currentPage.coerceIn(0, items.lastIndex)
    }

    var sliderDragging by remember { mutableStateOf(false) }
    var sliderDragPage by remember { mutableIntStateOf(normalizedRequest.initialIndex) }
    val displayPageIndex = if (sliderDragging) sliderDragPage else activePageIndex

    val pageTransforms = remember(items) { mutableStateMapOf<String, ImagePreviewTransformState>() }
    val resolvedItems = remember(items) { mutableStateMapOf<String, ImagePreviewPreparedItem>() }
    var verticalScale by remember(items) { mutableFloatStateOf(1f) }
    var verticalOffsetX by remember(items) { mutableFloatStateOf(0f) }
    var openingExternalImageKey by remember { mutableStateOf<String?>(null) }
    var savingImageKey by remember { mutableStateOf<String?>(null) }
    var savedImageKey by remember { mutableStateOf<String?>(null) }
    var pendingSavePermissionRequest by remember { mutableStateOf<PreviewImageSaveRequest?>(null) }
    val currentItem = items.getOrElse(activePageIndex) { items.first() }
    val currentPreparedItem = resolvedItems[currentItem.key]
    val currentTransform = pageTransforms.getOrPut(currentItem.key) { ImagePreviewTransformState() }
    val allowPaging = currentTransform.isAtRest
    val isCurrentImagePreparing = currentPreparedItem == null &&
        currentItem.imageModel == null &&
        currentItem.prepareImage != null

    fun jumpToPage(targetIndex: Int, animate: Boolean) {
        val clamped = targetIndex.coerceIn(0, items.lastIndex)
        pageTransforms[currentItem.key] = ImagePreviewTransformState()
        scope.launch {
            if (readingMode == ImagePreviewReadingMode.VerticalScroll) {
                if (animate) {
                    verticalListState.animateScrollToItem(clamped)
                } else {
                    verticalListState.scrollToItem(clamped)
                }
            } else {
                if (animate) {
                    pagerState.animateScrollToPage(clamped)
                } else {
                    pagerState.scrollToPage(clamped)
                }
            }
        }
    }

    fun switchReadingMode() {
        val preservedIndex = activePageIndex
        val nextMode = readingMode.next()
        readingMode = nextMode
        persistReadingMode(context, nextMode)
        verticalScale = 1f
        verticalOffsetX = 0f
        pageTransforms.clear()
        scope.launch {
            if (nextMode == ImagePreviewReadingMode.VerticalScroll) {
                verticalListState.scrollToItem(preservedIndex)
            } else {
                pagerState.scrollToPage(preservedIndex)
            }
        }
    }

    fun currentImageRequest(): PreviewImageSaveRequest {
        val prepared = resolvedItems[currentItem.key]
        return PreviewImageSaveRequest(
            key = currentItem.key,
            title = currentItem.title,
            imageModel = prepared?.imageModel ?: currentItem.imageModel,
            openPathOrUrl = prepared?.openPathOrUrl ?: currentItem.openPathOrUrl
        )
    }

    fun saveImage(request: PreviewImageSaveRequest) {
        if (savingImageKey != null) return
        savingImageKey = request.key
        scope.launch {
            try {
                val app = context.applicationContext as? AsmrApp
                    ?: error("Image client is unavailable")
                savePreviewImageToGallery(
                    context = context.applicationContext,
                    request = request,
                    httpClient = app.imageOkHttpClient
                )
                savingImageKey = null
                savedImageKey = request.key
                messageManager.showSuccess(appString(R.string.ui_saved_to_album))
                delay(1_500)
                if (savedImageKey == request.key) savedImageKey = null
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                messageManager.showError(appString(R.string.ui_failed_to_save_to_album))
            } finally {
                savingImageKey = null
            }
        }
    }

    val savePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pendingRequest = pendingSavePermissionRequest
        pendingSavePermissionRequest = null
        if (granted && pendingRequest != null) {
            saveImage(pendingRequest)
        } else if (!granted) {
            messageManager.showWarning(appString(R.string.ui_storage_permission_is_required_to_save_to_album))
        }
    }

    fun saveCurrentToGallery() {
        val saveRequest = currentImageRequest()
        val needsLegacyPermission = Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) != PackageManager.PERMISSION_GRANTED
        if (needsLegacyPermission) {
            pendingSavePermissionRequest = saveRequest
            savePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            saveImage(saveRequest)
        }
    }

    fun openCurrentWithOtherApp() {
        if (openingExternalImageKey != null) return
        val openRequest = currentImageRequest()
        if (resolvePreviewImageSaveSource(openRequest).location.isBlank()) {
            messageManager.showError(appString(R.string.ui_unable_to_open_path_is_empty))
            return
        }

        openingExternalImageKey = openRequest.key
        scope.launch {
            try {
                val app = context.applicationContext as? AsmrApp
                    ?: error("Image client is unavailable")
                val prepared = preparePreviewImageForExternalOpen(
                    context = context.applicationContext,
                    request = openRequest,
                    httpClient = app.imageOkHttpClient
                )
                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(prepared.uri, prepared.mimeType)
                    clipData = ClipData.newRawUri("image", prepared.uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(viewIntent, appString(R.string.ui_open_picture)).apply {
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(chooser)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: ActivityNotFoundException) {
                messageManager.showInfo(appString(R.string.ui_no_app_found_to_open))
            } catch (_: java.io.FileNotFoundException) {
                messageManager.showError(appString(R.string.ui_file_does_not_exist))
            } catch (_: Exception) {
                messageManager.showError(appString(R.string.ui_the_image_cannot_be_opened))
            } finally {
                openingExternalImageKey = null
            }
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        pageTransforms[currentItem.key] = ImagePreviewTransformState()
        pageTransforms.keys.toList().forEach { key ->
            if (key != currentItem.key) {
                pageTransforms[key] = ImagePreviewTransformState()
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val dialogView = LocalView.current
        DisposableEffect(dialogView) {
            (dialogView.parent as? DialogWindowProvider)?.window?.applyImagePreviewSystemBarStyle()
            onDispose {}
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ImagePreviewOverlayColor)
                .testTag(IMAGE_PREVIEW_DIALOG_TAG)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
            ) {
                AnimatedVisibility(
                    visible = hudVisible,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = layoutSpec.toolbarVerticalPaddingDp.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = currentItem.title.ifBlank { currentItem.openPathOrUrl.substringAfterLast('/').substringAfterLast('\\') },
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (canNavigate) {
                            Surface(
                                onClick = ::switchReadingMode,
                                shape = RoundedCornerShape(16.dp),
                                color = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier.testTag(IMAGE_PREVIEW_READING_MODE_TAG)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = if (readingMode == ImagePreviewReadingMode.VerticalScroll) {
                                            Icons.Rounded.SwapVert
                                        } else {
                                            Icons.Rounded.SwapHoriz
                                        },
                                        contentDescription = readingMode.label,
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = readingMode.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = ::openCurrentWithOtherApp,
                            enabled = openingExternalImageKey == null &&
                                savingImageKey == null &&
                                !isCurrentImagePreparing,
                            colors = actionColors,
                            modifier = Modifier.testTag(IMAGE_PREVIEW_OPEN_EXTERNAL_TAG)
                        ) {
                            if (openingExternalImageKey != null) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = appString(R.string.ui_open_with_another_app))
                            }
                        }
                        IconButton(
                            onClick = ::saveCurrentToGallery,
                            enabled = savingImageKey == null &&
                                openingExternalImageKey == null &&
                                savedImageKey != currentItem.key &&
                                !isCurrentImagePreparing,
                            colors = actionColors,
                            modifier = Modifier.testTag(IMAGE_PREVIEW_SAVE_TO_GALLERY_TAG)
                        ) {
                            if (savingImageKey != null) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp
                                )
                            } else if (savedImageKey == currentItem.key) {
                                Icon(Icons.Rounded.Check, contentDescription = appString(R.string.ui_saved_to_album))
                            } else {
                                Icon(Icons.Rounded.SaveAlt, contentDescription = appString(R.string.ui_save_to_album))
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            colors = actionColors,
                            modifier = Modifier.testTag(IMAGE_PREVIEW_CLOSE_TAG)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = appString(R.string.ui_close))
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds(),
                    contentAlignment = Alignment.Center
                ) {
                    if (readingMode == ImagePreviewReadingMode.VerticalScroll) {
                        var verticalViewportSize by remember { mutableStateOf(IntSize.Zero) }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .onSizeChanged { verticalViewportSize = it }
                                .pointerInput(items) {
                                    detectTapGestures(
                                        onTap = { hudVisible = !hudVisible },
                                        onDoubleTap = { tapOffset ->
                                            if (verticalScale > 1.01f) {
                                                verticalScale = 1f
                                                verticalOffsetX = 0f
                                            } else {
                                                val targetScale = 2.2f
                                                val width = verticalViewportSize.width.toFloat().coerceAtLeast(1f)
                                                val centerX = width / 2f
                                                val desiredOffsetX = (centerX - tapOffset.x) * (targetScale - 1f)
                                                val maxX = (width * (targetScale - 1f)) / 2f
                                                verticalScale = targetScale
                                                verticalOffsetX = desiredOffsetX.coerceIn(-maxX, maxX)
                                            }
                                        }
                                    )
                                }
                                .pointerInput(items) {
                                    awaitEachGesture {
                                        awaitFirstDown(requireUnconsumed = false)
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val pressedCount = event.changes.count { it.pressed }
                                            if (pressedCount == 0) break
                                            val width = verticalViewportSize.width.toFloat().coerceAtLeast(1f)
                                            if (pressedCount >= 2) {
                                                val zoom = event.calculateZoom()
                                                val pan = event.calculatePan()
                                                val nextScale = (verticalScale * zoom).coerceIn(1f, 4f)
                                                val maxX = ((width * (nextScale - 1f)) / 2f).coerceAtLeast(0f)
                                                verticalScale = nextScale
                                                verticalOffsetX = if (nextScale > 1.01f) {
                                                    (verticalOffsetX + pan.x).coerceIn(-maxX, maxX)
                                                } else {
                                                    0f
                                                }
                                                event.changes.forEach { change ->
                                                    if (change.positionChanged()) change.consume()
                                                }
                                            } else if (verticalScale > 1.01f) {
                                                val pan = event.calculatePan()
                                                if (abs(pan.x) > abs(pan.y) * 1.1f) {
                                                    val maxX = ((width * (verticalScale - 1f)) / 2f).coerceAtLeast(0f)
                                                    val nextX = (verticalOffsetX + pan.x).coerceIn(-maxX, maxX)
                                                    if (abs(nextX - verticalOffsetX) > 0.5f) {
                                                        verticalOffsetX = nextX
                                                        event.changes.forEach { change ->
                                                            if (change.positionChanged()) change.consume()
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                        ) {
                            LazyColumn(
                                state = verticalListState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer(
                                        scaleX = verticalScale,
                                        scaleY = verticalScale,
                                        translationX = verticalOffsetX
                                    )
                                    .testTag(IMAGE_PREVIEW_VERTICAL_LIST_TAG),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                itemsIndexed(
                                    items = items,
                                    key = { _, item -> item.key }
                                ) { _, item ->
                                    val transformState = pageTransforms.getOrPut(item.key) { ImagePreviewTransformState() }
                                    ImagePreviewPageHost(
                                        item = item,
                                        cachedPrepared = resolvedItems[item.key],
                                        onPrepared = { prepared -> resolvedItems[item.key] = prepared },
                                        state = transformState,
                                        onStateChange = { pageTransforms[item.key] = it },
                                        pageContent = { resolvedItem, state, onStateChange ->
                                            if (pageContent != null) {
                                                Box(modifier = Modifier.fillMaxWidth().height(360.dp)) {
                                                    pageContent(resolvedItem, state, onStateChange)
                                                }
                                            } else {
                                                VerticalComicImagePage(item = resolvedItem)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    } else {
                        val isRtlReading = readingMode == ImagePreviewReadingMode.HorizontalRtl
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier
                                .fillMaxSize()
                                .clipToBounds()
                                .testTag(IMAGE_PREVIEW_PAGER_TAG),
                            reverseLayout = isRtlReading,
                            beyondViewportPageCount = 0,
                            userScrollEnabled = canNavigate && allowPaging,
                            key = { index -> items[index].key }
                        ) { page ->
                            val item = items[page]
                            val transformState = pageTransforms.getOrPut(item.key) { ImagePreviewTransformState() }
                            ImagePreviewPageHost(
                                item = item,
                                cachedPrepared = resolvedItems[item.key],
                                onPrepared = { prepared -> resolvedItems[item.key] = prepared },
                                state = transformState,
                                onStateChange = { pageTransforms[item.key] = it },
                                pageContent = { resolvedItem, state, onStateChange ->
                                    if (pageContent != null) {
                                        pageContent(resolvedItem, state, onStateChange)
                                    } else {
                                        ImagePreviewPage(
                                            item = resolvedItem,
                                            state = state,
                                            onStateChange = onStateChange,
                                            readingMode = readingMode,
                                            canNavigate = canNavigate,
                                            onNavigatePrevious = {
                                                if (pagerState.currentPage > 0) {
                                                    jumpToPage(pagerState.currentPage - 1, animate = true)
                                                }
                                            },
                                            onNavigateNext = {
                                                if (pagerState.currentPage < items.lastIndex) {
                                                    jumpToPage(pagerState.currentPage + 1, animate = true)
                                                }
                                            },
                                            onToggleHud = { hudVisible = !hudVisible }
                                        )
                                    }
                                }
                            )
                        }

                        if (canNavigate && allowPaging && hudVisible) {
                            val leftGoesNext = isRtlReading
                            PreviewNavButton(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .padding(start = 12.dp)
                                    .testTag(if (leftGoesNext) IMAGE_PREVIEW_NEXT_TAG else IMAGE_PREVIEW_PREV_TAG),
                                onClick = {
                                    if (leftGoesNext) {
                                        if (pagerState.currentPage < items.lastIndex) {
                                            jumpToPage(pagerState.currentPage + 1, animate = true)
                                        }
                                    } else {
                                        if (pagerState.currentPage > 0) {
                                            jumpToPage(pagerState.currentPage - 1, animate = true)
                                        }
                                    }
                                },
                                icon = Icons.Rounded.ChevronLeft,
                                enabled = if (leftGoesNext) pagerState.currentPage < items.lastIndex else pagerState.currentPage > 0
                            )
                            PreviewNavButton(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .padding(end = 12.dp)
                                    .testTag(if (leftGoesNext) IMAGE_PREVIEW_PREV_TAG else IMAGE_PREVIEW_NEXT_TAG),
                                onClick = {
                                    if (leftGoesNext) {
                                        if (pagerState.currentPage > 0) {
                                            jumpToPage(pagerState.currentPage - 1, animate = true)
                                        }
                                    } else {
                                        if (pagerState.currentPage < items.lastIndex) {
                                            jumpToPage(pagerState.currentPage + 1, animate = true)
                                        }
                                    }
                                },
                                icon = Icons.Rounded.ChevronRight,
                                enabled = if (leftGoesNext) pagerState.currentPage > 0 else pagerState.currentPage < items.lastIndex
                            )
                        }
                    }

                    if (canNavigate && !hudVisible) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(12.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = Color.Black.copy(alpha = 0.52f)
                        ) {
                            Text(
                                text = "${displayPageIndex + 1} / ${items.size}",
                                modifier = Modifier
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                                    .testTag(IMAGE_PREVIEW_COUNT_TAG),
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.86f)
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = canNavigate && hudVisible,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = layoutSpec.footerVerticalPaddingDp.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "${displayPageIndex + 1} / ${items.size}",
                            modifier = Modifier.testTag(IMAGE_PREVIEW_COUNT_TAG),
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = 0.86f)
                        )
                        Slider(
                            value = displayPageIndex.toFloat(),
                            onValueChange = { rawValue ->
                                sliderDragging = true
                                sliderDragPage = rawValue.roundToInt().coerceIn(0, items.lastIndex)
                            },
                            onValueChangeFinished = {
                                val target = sliderDragPage.coerceIn(0, items.lastIndex)
                                sliderDragging = false
                                jumpToPage(target, animate = false)
                            },
                            valueRange = 0f..items.lastIndex.toFloat(),
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = Color.White,
                                inactiveTrackColor = Color.White.copy(alpha = 0.28f)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag(IMAGE_PREVIEW_SLIDER_TAG)
                        )
                    }
                }
            }
        }
    }
}

internal data class ImagePreviewTransformState(
    val scale: Float = 1f,
    val offset: Offset = Offset.Zero
) {
    val isAtRest: Boolean
        get() = scale <= 1.01f && abs(offset.x) < 0.5f && abs(offset.y) < 0.5f
}

@Composable
private fun ImagePreviewPageHost(
    item: ImagePreviewItem,
    cachedPrepared: ImagePreviewPreparedItem?,
    onPrepared: (ImagePreviewPreparedItem) -> Unit,
    state: ImagePreviewTransformState,
    onStateChange: (ImagePreviewTransformState) -> Unit,
    pageContent: @Composable (
        item: ImagePreviewItem,
        state: ImagePreviewTransformState,
        onStateChange: (ImagePreviewTransformState) -> Unit
    ) -> Unit
) {
    val prepared by produceState(
        initialValue = cachedPrepared ?: item.imageModel?.let { model ->
            ImagePreviewPreparedItem(imageModel = model, openPathOrUrl = item.openPathOrUrl)
        },
        key1 = item.key,
        key2 = cachedPrepared
    ) {
        if (value != null) return@produceState
        value = item.prepareImage?.invoke()
    }

    LaunchedEffect(item.key, prepared) {
        prepared?.let(onPrepared)
    }

    val displayItem = remember(item, prepared) {
        prepared?.let { resolved ->
            item.copy(
                imageModel = resolved.imageModel,
                openPathOrUrl = resolved.openPathOrUrl,
                prepareImage = null
            )
        } ?: item.copy(prepareImage = null)
    }

    pageContent(displayItem, state, onStateChange)
}

@Composable
private fun VerticalComicImagePage(
    item: ImagePreviewItem
) {
    val pageModifier = if (item.aspectRatio != null && item.aspectRatio > 0f) {
        Modifier
            .fillMaxWidth()
            .aspectRatio(item.aspectRatio.coerceIn(0.25f, 4f))
    } else {
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 280.dp)
    }

    Box(
        modifier = pageModifier,
        contentAlignment = Alignment.Center
    ) {
        if (item.imageModel == null) {
            AsmrImageLoadingPlaceholder(
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 0,
                indicatorSize = 36.dp
            )
            return
        }

        AsmrAsyncImage(
            model = item.imageModel,
            contentDescription = null,
            contentScale = ContentScale.FillWidth,
            modifier = Modifier.fillMaxWidth(),
            placeholderCornerRadius = 0,
            placeholder = { modifier ->
                PreviewImageFallback(
                    modifier = modifier.defaultMinSize(minHeight = 240.dp),
                    title = item.title,
                    failed = true
                )
            },
            loading = { modifier ->
                AsmrImageLoadingPlaceholder(
                    modifier = modifier.fillMaxSize().defaultMinSize(minHeight = 280.dp),
                    cornerRadius = 0,
                    indicatorSize = 36.dp
                )
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ImagePreviewPage(
    item: ImagePreviewItem,
    state: ImagePreviewTransformState,
    onStateChange: (ImagePreviewTransformState) -> Unit,
    readingMode: ImagePreviewReadingMode = ImagePreviewReadingMode.HorizontalLtr,
    canNavigate: Boolean = false,
    onNavigatePrevious: () -> Unit = {},
    onNavigateNext: () -> Unit = {},
    onToggleHud: () -> Unit = {}
) {
    var scale by rememberSaveable(item.key) { mutableFloatStateOf(1f) }
    var offsetX by rememberSaveable(item.key) { mutableFloatStateOf(0f) }
    var offsetY by rememberSaveable(item.key) { mutableFloatStateOf(0f) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    val latestReadingMode by rememberUpdatedState(readingMode)
    val latestCanNavigate by rememberUpdatedState(canNavigate)
    val latestOnNavigatePrevious by rememberUpdatedState(onNavigatePrevious)
    val latestOnNavigateNext by rememberUpdatedState(onNavigateNext)
    val latestOnToggleHud by rememberUpdatedState(onToggleHud)
    val latestOnStateChange by rememberUpdatedState(onStateChange)

    LaunchedEffect(item.key, state) {
        scale = state.scale
        offsetX = state.offset.x
        offsetY = state.offset.y
    }

    fun publish(newScale: Float, newOffset: Offset) {
        latestOnStateChange(ImagePreviewTransformState(scale = newScale, offset = newOffset))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(DefaultImagePreviewLayoutSpec.imageViewportPaddingDp.dp)
            .clipToBounds()
            .onSizeChanged { containerSize = it },
        contentAlignment = Alignment.Center
    ) {
        if (item.imageModel == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(item.key) {
                        detectTapGestures(
                            onTap = { tapOffset ->
                                val width = containerSize.width.toFloat().coerceAtLeast(1f)
                                when (resolveImagePreviewTapAction(tapOffset.x / width, latestReadingMode, latestCanNavigate)) {
                                    ImagePreviewTapAction.PreviousPage -> latestOnNavigatePrevious()
                                    ImagePreviewTapAction.NextPage -> latestOnNavigateNext()
                                    ImagePreviewTapAction.ToggleHud -> latestOnToggleHud()
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                AsmrImageLoadingPlaceholder(
                    modifier = Modifier.fillMaxSize(),
                    cornerRadius = 0,
                    indicatorSize = 40.dp
                )
            }
            return
        }

        AsmrAsyncImage(
            model = item.imageModel,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(item.key) {
                    detectTapGestures(
                        onTap = { tapOffset ->
                            if (scale > 1.01f) {
                                latestOnToggleHud()
                            } else {
                                val width = containerSize.width.toFloat().coerceAtLeast(1f)
                                when (resolveImagePreviewTapAction(tapOffset.x / width, latestReadingMode, latestCanNavigate)) {
                                    ImagePreviewTapAction.PreviousPage -> latestOnNavigatePrevious()
                                    ImagePreviewTapAction.NextPage -> latestOnNavigateNext()
                                    ImagePreviewTapAction.ToggleHud -> latestOnToggleHud()
                                }
                            }
                        },
                        onDoubleTap = { tapOffset ->
                            val width = containerSize.width.toFloat().coerceAtLeast(1f)
                            val height = containerSize.height.toFloat().coerceAtLeast(1f)
                            val nextScale = if (scale > 1.01f) 1f else 2.5f
                            val nextOffset = if (nextScale > 1.01f) {
                                clampImagePreviewOffset(
                                    offset = Offset(
                                        x = (width / 2f - tapOffset.x) * (nextScale - 1f),
                                        y = (height / 2f - tapOffset.y) * (nextScale - 1f)
                                    ),
                                    scale = nextScale,
                                    containerWidth = width,
                                    containerHeight = height
                                )
                            } else {
                                Offset.Zero
                            }
                            scale = nextScale
                            offsetX = nextOffset.x
                            offsetY = nextOffset.y
                            publish(nextScale, nextOffset)
                        }
                    )
                }
                .pointerInput(item.key) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount == 0) break
                            val width = containerSize.width.toFloat().coerceAtLeast(1f)
                            val height = containerSize.height.toFloat().coerceAtLeast(1f)

                            if (pressedCount >= 2) {
                                val zoom = event.calculateZoom()
                                val pan = event.calculatePan()
                                val nextScale = (scale * zoom).coerceIn(1f, 5f)
                                val nextOffset = clampImagePreviewOffset(
                                    offset = Offset(offsetX + pan.x, offsetY + pan.y),
                                    scale = nextScale,
                                    containerWidth = width,
                                    containerHeight = height
                                )
                                scale = nextScale
                                offsetX = nextOffset.x
                                offsetY = nextOffset.y
                                publish(nextScale, nextOffset)
                                event.changes.forEach { change ->
                                    if (change.positionChanged()) change.consume()
                                }
                            } else if (scale > 1.01f) {
                                val pan = event.calculatePan()
                                val nextOffset = clampImagePreviewOffset(
                                    offset = Offset(offsetX + pan.x, offsetY + pan.y),
                                    scale = scale,
                                    containerWidth = width,
                                    containerHeight = height
                                )
                                val atHorizontalEdge = abs(nextOffset.x - offsetX) < 0.5f &&
                                    abs(pan.x) > abs(pan.y) * 1.25f
                                if (!atHorizontalEdge) {
                                    offsetX = nextOffset.x
                                    offsetY = nextOffset.y
                                    publish(scale, nextOffset)
                                    event.changes.forEach { change ->
                                        if (change.positionChanged()) change.consume()
                                    }
                                }
                            }
                        }
                    }
                }
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offsetX,
                    translationY = offsetY
                ),
            placeholderCornerRadius = 0,
            placeholder = { modifier ->
                PreviewImageFallback(
                    modifier = modifier,
                    title = item.title,
                    failed = true
                )
            },
            loading = { modifier ->
                AsmrImageLoadingPlaceholder(
                    modifier = modifier.fillMaxSize(),
                    cornerRadius = 0,
                    indicatorSize = 40.dp
                )
            }
        )
    }
}

@Composable
private fun PreviewImageFallback(
    modifier: Modifier,
    title: String,
    failed: Boolean
) {
    val colorScheme = AsmrTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxSize(),
        color = Color.Transparent
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.ImageNotSupported,
                contentDescription = null,
                tint = colorScheme.textTertiary,
                modifier = Modifier.size(40.dp)
            )
            Text(
                text = if (failed) appString(R.string.ui_image_loading_failed) else title,
                color = colorScheme.textSecondary,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 10.dp)
            )
        }
    }
}

@Composable
private fun PreviewNavButton(
    modifier: Modifier,
    onClick: () -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = Color.Black.copy(alpha = if (enabled) 0.48f else 0.24f)
    ) {
        IconButton(onClick = onClick, enabled = enabled) {
            Icon(icon, contentDescription = null, tint = Color.White)
        }
    }
}
