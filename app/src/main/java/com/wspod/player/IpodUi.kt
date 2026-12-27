package com.wspod.player
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.basicMarquee

import org.json.JSONObject

import org.json.JSONTokener

import kotlinx.coroutines.launch

import androidx.compose.runtime.rememberCoroutineScope

import androidx.compose.foundation.gestures.detectVerticalDragGestures

import androidx.compose.animation.core.spring

import androidx.compose.animation.core.FastOutSlowInEasing

import androidx.compose.animation.core.AnimationSpec

import androidx.compose.ui.text.input.KeyboardType

import androidx.compose.foundation.layout.imePadding

import androidx.compose.ui.graphics.CompositingStrategy

import androidx.compose.ui.graphics.BlendMode

import androidx.compose.ui.draw.drawWithContent

import androidx.compose.foundation.layout.requiredSize

import androidx.compose.ui.unit.Constraints

import androidx.compose.ui.layout.Layout

import androidx.compose.ui.draw.clipToBounds

import androidx.compose.animation.core.Animatable

import androidx.compose.foundation.layout.offset

import kotlin.math.roundToInt

import androidx.compose.ui.unit.IntOffset

import androidx.compose.foundation.gestures.detectTransformGestures

import androidx.compose.runtime.mutableStateMapOf

import androidx.compose.ui.draw.rotate

import androidx.compose.ui.graphics.ImageBitmap

import androidx.compose.animation.AnimatedVisibility

import android.graphics.BitmapFactory

import androidx.compose.ui.layout.onSizeChanged

import androidx.compose.foundation.layout.systemBars

import androidx.compose.ui.platform.LocalFocusManager

import androidx.compose.runtime.withFrameNanos

import androidx.compose.foundation.lazy.LazyListState

import androidx.compose.ui.draw.drawBehind

import androidx.compose.foundation.gestures.animateScrollBy

import android.os.BatteryManager

import android.content.IntentFilter

import android.content.Intent

import android.content.Context

import android.content.BroadcastReceiver

import androidx.compose.foundation.layout.ime

import androidx.compose.foundation.layout.ExperimentalLayoutApi

import android.annotation.SuppressLint
import android.view.HapticFeedbackConstants
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs
import kotlin.math.atan2

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IpodApp(vm: IpodViewModel, onRequestAudioPermission: () -> Unit) {
    val app by vm.appState.collectAsState()
    val statusBarHostView = androidx.compose.ui.platform.LocalView.current
    LaunchedEffect(app.statusBar) {
        val activity = statusBarHostView.context.findActivity()
        if (activity != null) {
            val controller = androidx.core.view.WindowCompat.getInsetsController(activity.window, statusBarHostView)
            if (app.statusBar) {
                controller.hide(androidx.core.view.WindowInsetsCompat.Type.statusBars())
            } else {
                controller.show(androidx.core.view.WindowInsetsCompat.Type.statusBars())
            }
        }
    }
    val context = LocalContext.current
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val hideWheel = imeVisible

    LaunchedEffect(app.toastSeq) {
        val msg = app.toast
        if (msg != null && !((msg.contains("已识别到") || msg.contains("已扫描")) && msg.contains("本地"))) {
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(app.requestAudioPermissionSeq) { if (app.requestAudioPermissionSeq > 0L) onRequestAudioPermission() }
    LaunchedEffect(Unit) { vm.ensureLoginGuide() }
    BackHandler(enabled = app.stack.size > 1) { vm.onBack() }
    LaunchedEffect(app.frameRateCap, app.lowPerformance) {
        val activity = statusBarHostView.context.findActivity() ?: return@LaunchedEffect
        applyWindowFrameRate(activity, effectiveFrameRateCap(app))
    }
    val renderPolicy = RenderPolicy(
        lowPerformance = app.lowPerformance,
        foreground = app.appInForeground,
        frameRateCap = app.frameRateCap
    )

    CompositionLocalProvider(LocalRenderPolicy provides renderPolicy) {
    IpodTheme(app.themeMode) {
        val c = LocalIpodColors.current
        val backgroundFile = remember(app.customImageVersion) {
            CustomImageStore.randomPick(context, CustomImageStore.BACKGROUND)
        }
        val backgroundBitmap = remember(backgroundFile?.absolutePath, app.lowPerformance) {
            decodeLocalImage(backgroundFile?.absolutePath, if (app.lowPerformance) 1080 else 2200)
        }
        Box(
            modifier = Modifier.fillMaxSize()
                .background(Brush.radialGradient(listOf(c.deskCenter, c.deskEdge))),
            contentAlignment = Alignment.TopCenter
        ) {
            if (backgroundBitmap != null) {
                Image(
                    bitmap = backgroundBitmap,
                    contentDescription = null,
                    modifier = Modifier.matchParentSize(),
                    contentScale = ContentScale.Crop
                )
                Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.18f)))
            }
            val sbRes = androidx.compose.ui.platform.LocalContext.current.resources
            val sbHeightPx = remember {
                val sbId = sbRes.getIdentifier("status_bar_height", "dimen", "android")
                if (sbId > 0) sbRes.getDimensionPixelSize(sbId) else 0
            }
            val statusBarInsetDp = with(androidx.compose.ui.platform.LocalDensity.current) { sbHeightPx.toDp() }
            BoxWithConstraints(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars).padding(top = statusBarInsetDp)
            ) {
                val margin = 14.dp
                var frameHeight by remember { mutableStateOf(maxHeight) }
                var frameWidth by remember { mutableStateOf(maxWidth) }
                LaunchedEffect(maxHeight, maxWidth) {
                    if (maxHeight > frameHeight) frameHeight = maxHeight
                    if (maxWidth > frameWidth) frameWidth = maxWidth
                }
                val charging = rememberCharging()
                val cableFactor by animateFloatAsState(
                    targetValue = if (charging && !hideWheel) 1f else 0f,
                    animationSpec = tween(360),
                    label = "cableFactor"
                )
                val deviceRatio = 2.04f + 0.17f * cableFactor
                val deviceW = minOf(frameWidth - margin * 2f, frameHeight / deviceRatio, 430.dp)
                val deviceH = deviceW * 2.04f
                val cableH = deviceW * 0.17f * cableFactor
                val deviceCorner = deviceW * 0.112f
                val screenPad = deviceW * 0.035f
                val screenCorner = (deviceCorner - screenPad).coerceAtLeast(18.dp)
                val stickers = remember(app.customImageVersion) { CustomImageStore.list(context, CustomImageStore.STICKER) }
                var selectedSticker by remember { mutableStateOf<String?>(null) }
                val stickerTransforms = remember(app.customImageVersion) {
                    mutableStateMapOf<String, StickerTransform>().apply {
                        putAll(CustomImageStore.loadStickerTransforms(context))
                    }
                }
                BackHandler(enabled = app.stickerEditMode) {
                    CustomImageStore.saveStickerTransforms(context, stickerTransforms.toMap())
                    vm.setStickerEditMode(false)
                }

                Box(
                    modifier = Modifier.fillMaxWidth().height(frameHeight),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier.width(deviceW).height(deviceH)
                                .shadow(28.dp, RoundedCornerShape(deviceCorner), clip = false)
                                .clip(RoundedCornerShape(deviceCorner))
                                .background(Brush.verticalGradient(listOf(c.frontTop, c.frontMid, c.frontBottom)))
                                .drawBehind {
                                    drawRect(
                                        brush = Brush.radialGradient(
                                            colors = listOf(Color.White.copy(alpha = 0.09f), Color.Transparent),
                                            center = Offset(size.width * 0.32f, size.height * 0.05f),
                                            radius = size.width * 1.10f
                                        )
                                    )
                                }
                                .border(
                                    width = 3.dp,
                                    brush = Brush.verticalGradient(
                                        listOf(
                                            Color.White.copy(alpha = 0.18f),
                                            c.deviceBorder,
                                            c.deviceBorder.copy(alpha = 0.85f),
                                            Color.Black.copy(alpha = 0.50f)
                                        )
                                    ),
                                    shape = RoundedCornerShape(deviceCorner)
                                )
                        ) {
                            Box(
                                Modifier.fillMaxWidth().height(deviceH * 0.45f)
                                    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.05f), Color.Transparent)))
                            )
                            Box(
                                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(deviceH * 0.36f)
                                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.18f))))
                            )
                            Column(
                                modifier = Modifier.fillMaxSize().padding(
                                    start = screenPad, end = screenPad,
                                    top = screenPad, bottom = deviceW * 0.052f
                                )
                            ) {
                                Box(
                                    modifier = Modifier.fillMaxWidth().aspectRatio(1f)
                                        .shadow(10.dp, RoundedCornerShape(screenCorner), clip = false)
                                        .clip(RoundedCornerShape(screenCorner))
                                        .background(Brush.verticalGradient(listOf(c.screenTop, c.screenBottom)))
                                        .border(
                                            2.5.dp,
                                            Brush.verticalGradient(
                                                listOf(
                                                    c.deviceBorder.copy(alpha = 0.95f),
                                                    c.deviceBorder.copy(alpha = 0.75f),
                                                    Color.Black.copy(alpha = 0.40f)
                                                )
                                            ),
                                            RoundedCornerShape(screenCorner)
                                        )
                                        .padding(1.dp)
                                        .clip(RoundedCornerShape((screenCorner - 1.dp).coerceAtLeast(1.dp)))
                                ) {
                                    Box(Modifier.fillMaxSize()) {
                                        ScreenHost(vm, app)
                                        Box(
                                            Modifier.fillMaxSize().background(
                                                Brush.verticalGradient(
                                                    0f to Color.Black.copy(alpha = 0.08f),
                                                    0.14f to Color.Transparent,
                                                    0.86f to Color.Transparent,
                                                    1f to Color.Black.copy(alpha = 0.06f)
                                                )
                                            )
                                        )
                                    }
                                }

                                // Dock 永远是独立的固定高度槽位：页面切换/状态刷新不会参与它的测量与位置。
                                Box(
                                    modifier = Modifier.fillMaxWidth().height(42.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (app.showNowPlayingStrip) NowPlayingStrip(vm)
                                }

                                Box(
                                    modifier = Modifier.fillMaxWidth().weight(1f),
                                    contentAlignment = Alignment.Center
                                ) {
                                    androidx.compose.animation.AnimatedVisibility(
                                        visible = !hideWheel,
                                        enter = fadeIn(tween(220)),
                                        exit = fadeOut(tween(180)),
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        var wheelBoxW by remember { mutableStateOf(0.dp) }
                                        var wheelBoxH by remember { mutableStateOf(0.dp) }
                                        Box(
                                            modifier = Modifier.fillMaxSize()
                                                .onSizeChanged { sz ->
                                                    wheelBoxW = with(density) { sz.width.toDp() }
                                                    wheelBoxH = with(density) { sz.height.toDp() }
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            val wheelSize = minOf(wheelBoxW * 0.72f, wheelBoxH * 0.92f)
                                            if (wheelSize > 0.dp) {
                                                Box(
                                                    modifier = Modifier.size(wheelSize)
                                                        .shadow(12.dp, CircleShape, clip = false),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    ClickWheel(
                                                        Modifier.fillMaxSize(),
                                                        app.haptics,
                                                        vm::onCenter,
                                                        vm::onSector,
                                                        vm::onRotate,
                                                        showLabels = app.showWheelLabels,
                                                        onMenuLongPress = vm::onMenuLongPress
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            Box(
                                Modifier.fillMaxSize().padding(3.5.dp)
                                    .clip(RoundedCornerShape((deviceCorner - 3.5.dp).coerceAtLeast(2.dp)))
                                    .border(
                                        1.dp,
                                        Brush.verticalGradient(
                                            listOf(
                                                Color.White.copy(alpha = 0.10f),
                                                Color.White.copy(alpha = 0.02f),
                                                Color.Black.copy(alpha = 0.22f)
                                            )
                                        ),
                                        RoundedCornerShape((deviceCorner - 3.5.dp).coerceAtLeast(2.dp))
                                    )
                            )
                            if (app.stickerEditMode) {
                                Box(
                                    Modifier.matchParentSize()
                                        .background(Color.Black.copy(alpha = 0.12f))
                                        .pointerInput(Unit) {
                                            awaitPointerEventScope {
                                                while (true) {
                                                    val event = awaitPointerEvent()
                                                    event.changes.forEach { it.consume() }
                                                }
                                            }
                                        }
                                )
                            }
                            val stickerAreaWpx = with(density) { deviceW.toPx() }
                            val stickerAreaHpx = with(density) { deviceH.toPx() }
                            val stickerBaseSize = deviceW * 0.16f
                            stickers.forEach { file ->
                                val bmp = remember(file.absolutePath) { decodeLocalImage(file.absolutePath, 520) }
                                if (bmp != null) {
                                    val stickerName = file.name
                                    val tf = stickerTransforms[stickerName] ?: CustomImageStore.defaultStickerTransform(stickerName)
                                    val stickerSizeDp = (stickerBaseSize * tf.scale).coerceAtLeast(24.dp)
                                    val stickerSizePx = with(density) { stickerSizeDp.toPx() }
                                    val stickerOffX = (tf.x * stickerAreaWpx - stickerSizePx / 2f).roundToInt()
                                    val stickerOffY = (tf.y * stickerAreaHpx - stickerSizePx / 2f).roundToInt()
                                    val selected = app.stickerEditMode && selectedSticker == stickerName
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .offset { IntOffset(stickerOffX, stickerOffY) }
                                            .size(stickerSizeDp)
                                            .rotate(tf.rotation)
                                            .shadow(3.dp, RoundedCornerShape(8.dp), clip = false)
                                            .clip(RoundedCornerShape(8.dp))
                                            .then(
                                                if (app.stickerEditMode) {
                                                    Modifier
                                                        .border(
                                                            width = if (selected) 2.dp else 1.dp,
                                                            color = if (selected) Color.White else Color.White.copy(alpha = 0.55f),
                                                            shape = RoundedCornerShape(8.dp)
                                                        )
                                                        .pointerInput(stickerName) {
                                                            var lastSave = 0L
                                                            detectTransformGestures(panZoomLock = false) { _, pan, zoom, rotation ->
                                                                selectedSticker = stickerName
                                                                val cur = stickerTransforms[stickerName] ?: CustomImageStore.defaultStickerTransform(stickerName)
                                                                val newScale = (cur.scale * zoom).coerceIn(0.2f, 4f)
                                                                val newX = (cur.x + pan.x / stickerAreaWpx).coerceIn(0f, 1f)
                                                                val newY = (cur.y + pan.y / stickerAreaHpx).coerceIn(0f, 1f)
                                                                stickerTransforms[stickerName] = cur.copy(
                                                                    x = newX,
                                                                    y = newY,
                                                                    scale = newScale,
                                                                    rotation = cur.rotation + rotation
                                                                )
                                                                val now = System.currentTimeMillis()
                                                                if (now - lastSave > 300L) {
                                                                    lastSave = now
                                                                    CustomImageStore.saveStickerTransforms(context, stickerTransforms.toMap())
                                                                }
                                                            }
                                                        }
                                                } else {
                                                    Modifier
                                                }
                                            ),
                                        contentScale = ContentScale.Crop
                                    )
                                }
                            }
                            if (app.stickerEditMode) {
                                val selName = selectedSticker
                                Column(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = deviceW * 0.03f),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (selName != null) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            CompactAction("缩小", true) {
                                                val cur = stickerTransforms[selName] ?: CustomImageStore.defaultStickerTransform(selName)
                                                stickerTransforms[selName] = cur.copy(scale = (cur.scale * 0.82f).coerceIn(0.2f, 4f))
                                                CustomImageStore.saveStickerTransforms(context, stickerTransforms.toMap())
                                            }
                                            CompactAction("放大", true) {
                                                val cur = stickerTransforms[selName] ?: CustomImageStore.defaultStickerTransform(selName)
                                                stickerTransforms[selName] = cur.copy(scale = (cur.scale * 1.22f).coerceIn(0.2f, 4f))
                                                CustomImageStore.saveStickerTransforms(context, stickerTransforms.toMap())
                                            }
                                            CompactAction("旋转", true) {
                                                val cur = stickerTransforms[selName] ?: CustomImageStore.defaultStickerTransform(selName)
                                                stickerTransforms[selName] = cur.copy(rotation = cur.rotation + 15f)
                                                CustomImageStore.saveStickerTransforms(context, stickerTransforms.toMap())
                                            }
                                            CompactAction("删除", true) {
                                                val target = stickers.firstOrNull { it.name == selName }
                                                if (target != null) vm.deleteCustomImage(CustomImageStore.STICKER, target.absolutePath)
                                                selectedSticker = null
                                            }
                                        }
                                    } else {
                                        Text(
                                            "点击贴纸选中后用按钮调整，或直接拖动 / 双指缩放",
                                            color = Color.White.copy(alpha = 0.9f),
                                            fontSize = 10.sp
                                        )
                                    }
                                    Column(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(Brush.verticalGradient(listOf(c.headerTop, c.headerBottom)))
                                            .border(1.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                                            .clickable {
                                                CustomImageStore.saveStickerTransforms(context, stickerTransforms.toMap())
                                                vm.setStickerEditMode(false)
                                                selectedSticker = null
                                            }
                                            .padding(horizontal = 14.dp, vertical = 7.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text("完成贴纸编辑", color = c.headerText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                        if (cableFactor > 0.01f) {
                            ChargingCable(
                                modifier = Modifier.width(deviceW * 0.92f).height(cableH)
                                    .graphicsLayer { alpha = cableFactor },
                                borderColor = c.deviceBorder
                            )
                        }
                    }
                }
            }
        }


    }
    }
}
private fun screenContentKey(screen: IpodScreen): String = when (screen) {
    is IpodScreen.Main -> "main"
    is IpodScreen.ImportManager -> "import_manager"
    is IpodScreen.HomeTitleEdit -> "home_title"
    is IpodScreen.Guide -> "guide"
    is IpodScreen.ImageManager -> "image_manager_${screen.kind}"
    is IpodScreen.Search -> "search"
    is IpodScreen.Recent -> "recent"
    is IpodScreen.Local -> "local"
    is IpodScreen.Playlists -> "playlists"
    is IpodScreen.PlaylistList -> "playlistlist:${screen.providerKey}"
    is IpodScreen.PlaylistDetail -> "playlistdetail:${screen.playlistId}"
    is IpodScreen.Album -> "album:${screen.providerKey}:${screen.albumId}"
    is IpodScreen.Artist -> "artist:${screen.providerKey}:${screen.artistName}"
    is IpodScreen.Settings -> "settings"
    is IpodScreen.Provider -> "provider:${screen.providerKey}"
    is IpodScreen.Appearance -> "appearance"
    is IpodScreen.Repeat -> "repeat"
    is IpodScreen.LyricSize -> "lyricsize"
    is IpodScreen.LyricMode -> "lyricmode"
    is IpodScreen.Lyrics -> "lyrics"
    is IpodScreen.LyricTranslation -> "lyric_translation"
    is IpodScreen.LyricTranslationSize -> "lyric_translation_size"
    is IpodScreen.MobileData -> "mobile_data"
    is IpodScreen.MobileDataQuality -> "mobile_data_quality"
    is IpodScreen.Performance -> "performance"
    is IpodScreen.FrameRate -> "frame_rate"
    is IpodScreen.LoginGuide -> "login_guide"
    is IpodScreen.Login -> "login"
    is IpodScreen.Playback -> "playback"
    is IpodScreen.ThemeColors -> "theme_colors"
    is IpodScreen.Quality -> "quality"
    is IpodScreen.PlaylistPicker -> "playlist_picker"
    is IpodScreen.PhoneLogin -> "phone_login_${screen.providerKey}"
    is IpodScreen.EmbeddedLogin -> "embedded_login_${screen.providerKey}"
    is IpodScreen.About -> "about"
    is IpodScreen.NowPlaying -> "nowplaying"
}

@Composable
private fun ScreenHost(vm: IpodViewModel, app: AppState) {
    val top = app.stack.lastOrNull() ?: return
    val renderPolicy = LocalRenderPolicy.current
    val strictLowFps = app.frameRateCap in 1..59
    val fixedHeader = top !is IpodScreen.NowPlaying && top !is IpodScreen.EmbeddedLogin
    Column(Modifier.fillMaxSize()) {
        if (fixedHeader) {
            ScreenHeader(screenTitle(top, app))
        }
        AnimatedContent(
            targetState = top,
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentKey = { screenContentKey(it) },
            transitionSpec = {
                val initial = initialState
                val target = targetState
                val dir = app.navDirection
                when {
                    strictLowFps -> fadeIn(tween(1)) togetherWith fadeOut(tween(1))
                    app.lowPerformance || !renderPolicy.allowDecorativeMotion -> fadeIn(tween(130)) togetherWith fadeOut(tween(100))
                    target is IpodScreen.NowPlaying -> (
                        slideInVertically(tween(340)) { h -> h / 4 } + fadeIn(tween(280))
                    ) togetherWith (
                        slideOutVertically(tween(260)) { h -> -h / 8 } + fadeOut(tween(200))
                    )
                    initial is IpodScreen.NowPlaying -> (
                        slideInVertically(tween(300)) { h -> -h / 8 } + fadeIn(tween(240))
                    ) togetherWith (
                        slideOutVertically(tween(340)) { h -> h / 4 } + fadeOut(tween(220))
                    )
                    dir >= 0 -> (
                        slideInHorizontally(tween(300)) { w -> w / 3 } + fadeIn(tween(240))
                    ) togetherWith (
                        slideOutHorizontally(tween(300)) { w -> -w / 3 } + fadeOut(tween(180))
                    )
                    else -> (
                        slideInHorizontally(tween(300)) { w -> -w / 3 } + fadeIn(tween(240))
                    ) togetherWith (
                        slideOutHorizontally(tween(300)) { w -> w / 3 } + fadeOut(tween(180))
                    )
                }
            },
            label = "ScreenTransition"
        ) { screen ->
            val items = vm.itemsFor(screen)
            when (screen) {
                is IpodScreen.NowPlaying -> NowPlayingScreen(vm)
                is IpodScreen.Search -> SearchScreen(vm, screen.query, items, screen.sel, app.searchLoading, app.touch, app.searchSource, vm::onRowClick)
                is IpodScreen.Provider -> ProviderScreen(vm, screen, app, app.touch, vm::onRowClick)
                is IpodScreen.ImportManager -> ImportManagerScreen(vm, app)
                is IpodScreen.HomeTitleEdit -> HomeTitleEditScreen(vm, app)
                is IpodScreen.ImageManager -> ImageManagerScreen(vm, screen, app)
                is IpodScreen.PhoneLogin -> PhoneLoginScreen(vm, screen.providerKey, app)
                is IpodScreen.EmbeddedLogin -> EmbeddedLoginScreen(vm, screen.providerKey)
                is IpodScreen.About -> AboutScreen(vm, screen, items, app.touch)
                else -> ListScreen(screenTitle(screen, app), items, screen.sel, screen !is IpodScreen.About && screen !is IpodScreen.Guide, app.touch, vm::onRowClick)
            }
        }
    }
}

private fun titleFor(screen: IpodScreen): String = when (screen) {
    is IpodScreen.Main -> "iPod"
    is IpodScreen.Search -> "搜索"
    is IpodScreen.Recent -> "最近播放"
    is IpodScreen.Local -> "本地音乐"
    is IpodScreen.Playlists -> "歌单"
    is IpodScreen.PlaylistList -> "歌单 · " + (ProviderId.values().firstOrNull { it.key == screen.providerKey }?.label ?: "平台")
    is IpodScreen.PlaylistDetail -> screen.title
    is IpodScreen.Album -> screen.title
    is IpodScreen.Artist -> screen.artistName
    is IpodScreen.Settings -> "设置"
    is IpodScreen.Provider -> ProviderId.values().firstOrNull { it.key == screen.providerKey }?.label ?: "来源"
    is IpodScreen.Appearance -> "外观"
    is IpodScreen.Repeat -> "重复"
    is IpodScreen.LyricSize -> "歌词字号"
    is IpodScreen.LyricMode -> "歌词模式"
    is IpodScreen.Lyrics -> "歌词"
    is IpodScreen.LyricTranslation -> "歌词翻译"
    is IpodScreen.LyricTranslationSize -> "翻译字号"
    is IpodScreen.MobileData -> "移动数据"
    is IpodScreen.MobileDataQuality -> "移动数据音质"
    is IpodScreen.Performance -> "性能"
    is IpodScreen.FrameRate -> "帧率上限"
    is IpodScreen.LoginGuide -> "欢迎使用"
    is IpodScreen.Login -> "登录"
    is IpodScreen.Playback -> "播放页"
    is IpodScreen.ThemeColors -> "配色"
    is IpodScreen.Quality -> "音质"
    is IpodScreen.PlaylistPicker -> "添加到歌单"
    is IpodScreen.PhoneLogin -> "登录"
    is IpodScreen.EmbeddedLogin -> "登录"
    is IpodScreen.About -> "关于"
    is IpodScreen.ImportManager -> "导入歌单"
    is IpodScreen.HomeTitleEdit -> "首页标题"
    is IpodScreen.Guide -> "操作指南"
    is IpodScreen.ImageManager -> "图片管理"
    is IpodScreen.NowPlaying -> "正在播放"
}

private fun screenTitle(screen: IpodScreen, app: AppState): String =
    if (screen is IpodScreen.Main) app.homeTitle.ifBlank { "W's pod" } else titleFor(screen)

@Composable
private fun ScreenHeader(title: String) {
    val c = LocalIpodColors.current
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(44.dp).background(Brush.verticalGradient(listOf(c.headerTop, c.headerBottom)))) {
            Text(title, color = c.headerText, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.Center).padding(horizontal = 16.dp))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.headerLine))
    }
}

@Composable
private fun ListScreen(title: String, items: List<MenuItem>, selected: Int, showSelection: Boolean, touchEnabled: Boolean, onRowClick: (Int) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        MenuList(items, selected, showSelection, touchEnabled, onRowClick, Modifier.fillMaxWidth().weight(1f))
    }
}

@Composable
private fun AboutScreen(vm: IpodViewModel, screen: IpodScreen.About, items: List<MenuItem>, touchEnabled: Boolean) {
    val c = LocalIpodColors.current
    val renderPolicy = LocalRenderPolicy.current
    val listState = rememberLazyListState()
    val safeSelected = if (items.isEmpty()) -1 else screen.sel.coerceIn(0, items.lastIndex)
    LaunchedEffect(safeSelected, items.size, renderPolicy.allowDecorativeMotion) {
        if (safeSelected >= 0) centerLazyItem(listState, safeSelected, if (renderPolicy.allowDecorativeMotion) 130 else 0)
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        itemsIndexed(items) { index, item ->
            if (item.action == "donate_section") {
                DonationSection(vm)
            } else {
                MenuRowContent(
                    item = item,
                    selected = index == screen.sel,
                    showSelection = false,
                    touchEnabled = touchEnabled,
                    onClick = { vm.onRowClick(index) }
                )
            }
            if (index < items.lastIndex) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.rowLine))
            }
        }
    }
}

@Composable
private fun DonationSection(vm: IpodViewModel) {
    val c = LocalIpodColors.current
    var zoom by remember { mutableStateOf<String?>(null) }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("打赏渠道", color = c.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(2.dp))
        Text(
            "如果 W's pod 对你有帮助，欢迎鼓励一下作者",
            color = c.subText, fontSize = 11.sp, lineHeight = 15.sp, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(10.dp))
        Image(
            painter = painterResource(R.drawable.wspod_reward),
            contentDescription = "微信赞赏码",
            contentScale = ContentScale.Fit,
            modifier = Modifier.width(218.dp).aspectRatio(1f)
                .clip(RoundedCornerShape(12.dp))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { zoom = "reward" }
                .border(1.dp, c.rowLine, RoundedCornerShape(12.dp))
        )
        Spacer(Modifier.height(4.dp))
        Text("微信赞赏码 · 点击放大", color = c.subText, fontSize = 10.sp)
        Spacer(Modifier.height(12.dp))
        Image(
            painter = painterResource(R.drawable.wspod_afdian),
            contentDescription = "爱发电赞赏码",
            contentScale = ContentScale.Fit,
            modifier = Modifier.width(240.dp).aspectRatio(720f / 1022f)
                .clip(RoundedCornerShape(12.dp))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { zoom = "afdian" }
                .border(1.dp, c.rowLine, RoundedCornerShape(12.dp))
        )
        Spacer(Modifier.height(4.dp))
        Text("爱发电 · 点击放大", color = c.subText, fontSize = 10.sp)
        Spacer(Modifier.height(8.dp))
        Text(
            "https://afdian.com/a/waran258",
            color = c.check,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clip(RoundedCornerShape(8.dp))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { vm.openDonationPage() }
                .padding(horizontal = 10.dp, vertical = 7.dp)
        )
        Spacer(Modifier.height(4.dp))
    }
    val zoomKey = zoom
    if (zoomKey != null) {
        Dialog(onDismissRequest = { zoom = null }) {
            Column(
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(c.screenTop)
                    .border(1.dp, c.deviceBorder, RoundedCornerShape(18.dp))
                    .padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Image(
                    painter = painterResource(if (zoomKey == "reward") R.drawable.wspod_reward else R.drawable.wspod_afdian),
                    contentDescription = if (zoomKey == "reward") "微信赞赏码" else "爱发电赞赏码",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().aspectRatio(if (zoomKey == "reward") 1f else 720f / 1022f)
                        .clip(RoundedCornerShape(10.dp))
                )
                Spacer(Modifier.height(8.dp))
                Text("点击空白处关闭", color = c.subText, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun ImportManagerScreen(vm: IpodViewModel, app: AppState) {
    val c = LocalIpodColors.current
    val inputState = remember { mutableStateOf("") }
    val busyState = remember { mutableStateOf(false) }
    val messageState = remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busyState.value = true
            messageState.value = "正在读取文件…"
            vm.importPlaylistFromUri(uri) { _, msg ->
                busyState.value = false
                messageState.value = msg
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxWidth().weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            BasicTextField(
                value = inputState.value,
                onValueChange = { inputState.value = it },
                textStyle = TextStyle(color = c.text, fontSize = 16.sp),
                cursorBrush = SolidColor(c.text),
                maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    if (inputState.value.isNotBlank() && !busyState.value) {
                        focusManager.clearFocus()
                        busyState.value = true
                        messageState.value = "正在导入…"
                        vm.importPlaylistFromText(inputState.value) { ok, msg ->
                            busyState.value = false
                            messageState.value = msg
                            if (ok) inputState.value = ""
                        }
                    }
                }),
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(Brush.verticalGradient(listOf(c.wheelTop, c.wheelBottom)))
                    .border(1.dp, c.wheelEdge, RoundedCornerShape(6.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (inputState.value.isEmpty()) Text("粘贴歌单链接或 M3U / JSON / CSV", color = c.mutedText, fontSize = 16.sp, maxLines = 1)
                        inner()
                    }
                }
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CompactAction("导入文本/链接", !busyState.value && inputState.value.isNotBlank()) {
                    focusManager.clearFocus()
                    busyState.value = true
                    messageState.value = "正在导入…"
                    vm.importPlaylistFromText(inputState.value) { ok, msg ->
                        busyState.value = false
                        messageState.value = msg
                        if (ok) inputState.value = ""
                    }
                }
                CompactAction("选择本地文件", !busyState.value) {
                    focusManager.clearFocus()
                    picker.launch(arrayOf("*/*"))
                }
            }
            if (messageState.value.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(messageState.value, color = c.subText, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(6.dp))
            Text("已导入 ${app.importedPlaylists.size} 个歌单", color = c.subText, fontSize = 11.sp)
            Spacer(Modifier.height(2.dp))
            if (app.importedPlaylists.isEmpty()) {
                Text(
                    "还没有导入歌单。支持网易云 / QQ / 酷狗公开歌单链接、Apple 专辑/单曲、音频直链，以及 M3U / JSON / CSV。",
                    color = c.mutedText, fontSize = 11.sp, lineHeight = 14.sp
                )
            }
            app.importedPlaylists.forEach { p ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f).clickable { vm.openImportedPlaylist(p.id) }) {
                        Text(p.name, color = c.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${p.tracks.size} 首 · ${p.source}", color = c.subText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                        "删除",
                        color = Color(0xFFE53935),
                        fontSize = 12.sp,
                        modifier = Modifier.clickable { vm.deleteImportedPlaylist(p.id) }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactAction(label: String, enabled: Boolean, onClick: () -> Unit) {
    val c = LocalIpodColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (enabled) 0.70f else 0.28f),
                        c.wheelTop,
                        c.wheelBottom,
                        c.wheelBottom.copy(alpha = 0.95f)
                    )
                )
            )
            .border(1.dp, c.wheelEdge, RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Box(
            Modifier
                .matchParentSize()
                .padding(1.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = if (enabled) 0.38f else 0.12f),
                        0.45f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.10f)
                    )
                )
        )
        Text(
            label,
            color = if (enabled) c.text else c.mutedText,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 14.sp
        )
    }
}

@Composable
private fun HomeTitleEditScreen(vm: IpodViewModel, app: AppState) {
    val c = LocalIpodColors.current
    val textState = remember { mutableStateOf(app.homeTitle) }
    val focusManager = LocalFocusManager.current
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().padding(10.dp)) {
            BasicTextField(
                value = textState.value,
                onValueChange = { if (it.length <= 20) textState.value = it },
                singleLine = true,
                textStyle = TextStyle(color = c.text, fontSize = 16.sp),
                cursorBrush = SolidColor(c.text),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    focusManager.clearFocus()
                    vm.setHomeTitle(textState.value)
                    vm.onBack()
                }),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
                    .background(Brush.verticalGradient(listOf(c.wheelTop, c.wheelBottom)))
                    .border(1.dp, c.wheelEdge, RoundedCornerShape(6.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (textState.value.isEmpty()) Text("W's pod", color = c.mutedText, fontSize = 16.sp, maxLines = 1)
                        inner()
                    }
                }
            )
            Spacer(Modifier.height(8.dp))
            Text("首页顶部显示的文字，最多 20 个字符；留空恢复 W's pod。", color = c.subText, fontSize = 11.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CompactAction("保存", true) {
                    focusManager.clearFocus()
                    vm.setHomeTitle(textState.value)
                    vm.onBack()
                }
                CompactAction("取消", true) {
                    focusManager.clearFocus()
                    vm.onBack()
                }
            }
        }
    }
}
@Composable
private fun SearchScreen(
    vm: IpodViewModel,
    query: String,
    items: List<MenuItem>,
    selected: Int,
    loading: Boolean,
    touchEnabled: Boolean,
    searchSource: String,
    onRowClick: (Int) -> Unit
) {
    val c = LocalIpodColors.current
    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(c.headerTop, c.headerBottom)))
                .padding(horizontal = 6.dp, vertical = 4.dp)
        ) {
            BasicTextField(
                value = query, onValueChange = vm::onSearchQueryChange, singleLine = true,
                textStyle = TextStyle(color = c.text, fontSize = 14.sp), cursorBrush = SolidColor(c.text),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { vm.onSearchSubmit() }),
                modifier = Modifier.fillMaxWidth().height(34.dp).clip(RoundedCornerShape(6.dp))
                    .background(Brush.verticalGradient(listOf(c.wheelTop, c.wheelBottom)))
                    .border(1.dp, c.wheelEdge, RoundedCornerShape(6.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) Text("搜索歌名、艺术家或专辑", color = c.mutedText, fontSize = 13.sp, maxLines = 1)
                        inner()
                    }
                }
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.headerLine))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SourceChip("全部", searchSource == "all") { vm.onSearchSourceChange("all") }
            ProviderId.values().filter { it != ProviderId.APPLE || APPLE_FEATURE_ENABLED }.forEach { pid ->
                SourceChip(pid.label, searchSource == pid.key) { vm.onSearchSourceChange(pid.key) }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.rowLine))
        MenuList(items, selected, true, touchEnabled, onRowClick, Modifier.fillMaxWidth().weight(1f))
    }
}

@Composable
private fun SourceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = LocalIpodColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(
                if (selected) {
                    Brush.verticalGradient(listOf(c.wheelBottom, c.wheelMid, c.wheelBottom))
                } else {
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.62f),
                            c.wheelTop,
                            c.wheelBottom
                        )
                    )
                }
            )
            .border(
                1.dp,
                if (selected) Color.Black.copy(alpha = 0.35f) else c.wheelEdge,
                RoundedCornerShape(7.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Box(
            Modifier
                .matchParentSize()
                .padding(1.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = if (selected) 0.16f else 0.40f),
                        0.5f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.10f)
                    )
                )
        )
        Text(
            label,
            color = if (selected) c.text else c.subText,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 13.sp
        )
    }
}

@Composable
private fun ProviderScreen(vm: IpodViewModel, screen: IpodScreen.Provider, app: AppState, touchEnabled: Boolean, onRowClick: (Int) -> Unit) {
    val c = LocalIpodColors.current
    val provider = ProviderId.values().firstOrNull { it.key == screen.providerKey } ?: ProviderId.NETEASE
    val cookie = app.cookieDrafts[provider.key] ?: ""
    Column(Modifier.fillMaxSize()) {
        when (provider) {
            ProviderId.NETEASE, ProviderId.QQ, ProviderId.KUGOU -> {
                Text("推荐使用『内置登录页』：在应用内网页里登录账号，点完成登录会自动保存 Cookie；也可以手动粘贴 Cookie。",
                    color = c.subText, fontSize = 10.sp, lineHeight = 13.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) {
                    BasicTextField(
                        value = cookie, onValueChange = { vm.updateCookieDraft(provider.key, it) },
                        textStyle = TextStyle(color = c.text, fontSize = 11.sp, lineHeight = 14.sp),
                        cursorBrush = SolidColor(c.text), maxLines = 4,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
                            .background(Brush.verticalGradient(listOf(c.wheelTop, c.wheelBottom)))
                            .border(1.dp, c.wheelEdge, RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        decorationBox = { inner -> Box { if (cookie.isEmpty()) Text("粘贴 Cookie，可留空", color = c.mutedText, fontSize = 11.sp); inner() } }
                    )
                }
                Spacer(Modifier.height(4.dp))
            }
            ProviderId.APPLE -> {
                val installed = if (app.appleInstalled) "已检测到 Apple Music" else "未检测到 Apple Music"
                Text("$installed · 本机可读 ${app.appleLocalCount} 首\n搜索使用 iTunes 公开接口，可显示封面/专辑/歌手并播放 30 秒官方预览；本机资料库受系统限制可能读不到。",
                    color = c.subText, fontSize = 10.sp, lineHeight = 13.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
            }
            ProviderId.LOCAL -> {
                Text("读取设备本地音频文件，需要授予音频权限。所有本机绑定都在这个设置页面完成。",
                    color = c.subText, fontSize = 10.sp, lineHeight = 13.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.rowLine))
        MenuList(app.items, screen.sel, true, touchEnabled, onRowClick, Modifier.fillMaxWidth().weight(1f))
    }
}

@Composable
private fun MenuList(
    items: List<MenuItem>,
    selected: Int,
    showSelection: Boolean,
    touchEnabled: Boolean,
    onRowClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalIpodColors.current
    val renderPolicy = LocalRenderPolicy.current
    val listState = rememberLazyListState()
    val safeSelected = if (items.isEmpty()) -1 else selected.coerceIn(0, items.lastIndex)
    LaunchedEffect(safeSelected, items.size, renderPolicy.allowDecorativeMotion) {
        if (safeSelected >= 0) centerLazyItem(listState, safeSelected, if (renderPolicy.allowDecorativeMotion) 130 else 0)
    }
    LazyColumn(state = listState, modifier = modifier) {
        itemsIndexed(items) { index, item ->
            MenuRowContent(
                item = item,
                selected = index == selected,
                showSelection = showSelection,
                touchEnabled = touchEnabled,
                onClick = { onRowClick(index) }
            )
            if (index < items.lastIndex) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.rowLine))
            }
        }
    }
}

private suspend fun centerLazyItem(state: LazyListState, index: Int, durationMs: Int = 150) {
    if (index < 0) return
    var guard = 0
    while (guard < 4) {
        val layout = state.layoutInfo
        val visible = layout.visibleItemsInfo.firstOrNull { it.index == index }
        if (visible != null) {
            val delta = (visible.offset + visible.size / 2f) - layout.viewportSize.height / 2f
            if (kotlin.math.abs(delta) > 0.5f) {
                if (durationMs <= 0) state.scrollBy(delta) else state.animateScrollBy(delta, tween(durationMs))
            }
            return
        }
        val approx = (index - 1).coerceAtLeast(0)
        state.scrollToItem(approx)
        withFrameNanos { }
        guard++
    }
}

@Composable
private fun MenuRowContent(item: MenuItem, selected: Boolean, showSelection: Boolean, touchEnabled: Boolean, onClick: () -> Unit) {
    val c = LocalIpodColors.current
    val renderPolicy = LocalRenderPolicy.current
    val active = selected && showSelection
    val activeAlpha by animateFloatAsState(
        if (active) 1f else 0f,
        if (renderPolicy.allowDecorativeMotion) tween(180) else snap(),
        label = "rowActive"
    )
    val titleColor = lerp(c.text, Color.White, activeAlpha)
    val subColor = lerp(c.subText, Color.White.copy(alpha = 0.92f), activeAlpha)
    val valueColor = lerp(c.mutedText, Color.White.copy(alpha = 0.92f), activeAlpha)
    val iconColor = lerp(c.chevron, Color.White.copy(alpha = 0.92f), activeAlpha)
    val checkColor = lerp(c.check, Color.White, activeAlpha)
    val enabled = touchEnabled && (item.trackId != null || item.action != null)
    val hasThumb = !item.imageUrl.isNullOrBlank() || item.trackId != null
    val thumbBitmap = rememberArtwork(item.imageUrl)
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = if (hasThumb) 54.dp else 46.dp)
            .then(if (activeAlpha > 0.01f) Modifier.background(Brush.verticalGradient(c.selection.map { it.copy(alpha = it.alpha * activeAlpha) })) else Modifier)
            .clickable(enabled = enabled, interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (hasThumb) {
            Box(Modifier.size(38.dp).shadow(3.dp, RoundedCornerShape(4.dp), clip = false)
                .clip(RoundedCornerShape(4.dp))
                .background(Brush.verticalGradient(listOf(c.wheelTop, c.wheelBottom)))) {
                if (thumbBitmap != null) {
                    Image(bitmap = thumbBitmap.asImageBitmap(), contentDescription = null,
                        modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else if (item.trackId != null) {
                    CoverArt(item.trackId, Modifier.fillMaxSize())
                }
            }
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(item.title, color = titleColor, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!item.subtitle.isNullOrEmpty()) {
                Spacer(Modifier.height(1.dp))
                Text(item.subtitle, color = subColor, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        item.value?.let { v -> Spacer(Modifier.width(8.dp)); Text(v, color = valueColor, fontSize = 12.sp, maxLines = 1) }
        if (item.vip) { Spacer(Modifier.width(3.dp)); Text("V", color = Color(0xFF2F80ED), fontSize = 12.sp, fontWeight = FontWeight.Bold) }
        if (item.check) { Spacer(Modifier.width(8.dp)); Text("✓", color = checkColor, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        if (item.chevron) { Spacer(Modifier.width(4.dp)); Text("›", color = iconColor, fontSize = 20.sp, fontWeight = FontWeight.Light) }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun MarqueeText(
    text: String,
    color: Color,
    fontSize: androidx.compose.ui.unit.TextUnit,
    fontWeight: FontWeight = FontWeight.Normal,
    modifier: Modifier = Modifier,
    lineHeight: androidx.compose.ui.unit.TextUnit = androidx.compose.ui.unit.TextUnit.Unspecified,
    centerWhenFits: Boolean = true
) {
    val renderPolicy = LocalRenderPolicy.current
    var overflowed by remember(text) { mutableStateOf(false) }
    if (overflowed && renderPolicy.allowDecorativeMotion) {
        Text(
            text = text,
            color = color,
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = fontWeight,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            modifier = modifier.clipToBounds().basicMarquee(
                iterations = Int.MAX_VALUE,
                initialDelayMillis = 1400,
                velocity = 26.dp
            )
        )
    } else {
        Text(
            text = text,
            color = color,
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = fontWeight,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (centerWhenFits) TextAlign.Center else TextAlign.Start,
            modifier = modifier,
            onTextLayout = { result -> if (result.hasVisualOverflow) overflowed = true }
        )
    }
}
@Composable
private fun NowPlayingStrip(vm: IpodViewModel) {
    val c = LocalIpodColors.current
    val pb by vm.playback.collectAsState()
    val track = pb.current
    val bitmap = rememberTrackArtwork(track)
    val duration = if (pb.durationMs > 0L) pb.durationMs else (track?.durationSec ?: 0) * 1000L
    Column(
        modifier = Modifier.fillMaxWidth().height(42.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = vm::openNowPlayingFromStrip
            )
    ) {
        Row(
            Modifier.fillMaxWidth().weight(1f).padding(horizontal = 6.dp, vertical = 1.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(26.dp)
                    .shadow(4.dp, RoundedCornerShape(3.dp), clip = false)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Brush.verticalGradient(listOf(c.wheelTop, c.wheelBottom)))
            ) {
                if (track != null) {
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap.asImageBitmap(), contentDescription = null,
                            modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop
                        )
                    } else CoverArt(track.key, Modifier.fillMaxSize())
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                MarqueeText(
                    text = track?.title ?: "未播放", color = c.text, fontSize = 11.sp, lineHeight = 13.sp,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth(),
                    centerWhenFits = false
                )
                Text(
                    if (track != null) track.artist else "点击查看正在播放",
                    color = c.subText, fontSize = 9.sp, lineHeight = 11.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier.size(28.dp).clip(RoundedCornerShape(6.dp))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        if (track != null) vm.togglePlay()
                    },
                contentAlignment = Alignment.Center
            ) {
                if (pb.isPlaying) {
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(3.dp).height(11.dp).background(c.statusText, RoundedCornerShape(1.dp)))
                        Box(Modifier.width(3.dp).height(11.dp).background(c.statusText, RoundedCornerShape(1.dp)))
                    }
                } else {
                    Canvas(Modifier.size(width = 9.dp, height = 11.dp)) {
                        val p = Path().apply { moveTo(0f, 0f); lineTo(size.width, size.height / 2f); lineTo(0f, size.height); close() }
                        drawPath(p, c.statusText)
                    }
                }
            }
            Spacer(Modifier.width(4.dp))
            Text(
                if (pb.isPlaying) "播放中" else "已暂停",
                color = c.statusText, fontSize = 9.sp, lineHeight = 11.sp,
                maxLines = 1, softWrap = false
            )
            Spacer(Modifier.width(2.dp))
        }
        StripProgress(vm.positionMs, duration)
    }
}

@Composable
private fun StripProgress(positionFlow: StateFlow<Long>, durationMs: Long) {
    val c = LocalIpodColors.current
    val pos by positionFlow.collectAsState()
    val fraction = if (durationMs > 0L) (pos.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    Box(Modifier.fillMaxWidth().height(2.dp).background(c.progressTrack.copy(alpha = 0.35f))) {
        Box(Modifier.fillMaxWidth(fraction).height(2.dp).background(Brush.horizontalGradient(c.progressFill)))
    }
}

@Composable
private fun NowPlayingHeader(
    qualityEnabled: Boolean,
    showCoverButton: Boolean,
    addToPlaylistEnabled: Boolean,
    repeatMode: RepeatMode,
    onAddToPlaylist: () -> Unit,
    onCycleRepeat: () -> Unit,
    onQualityClick: () -> Unit,
    onCoverClick: () -> Unit,
    trackTitle: String = "正在播放"
) {
    val c = LocalIpodColors.current
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(44.dp).background(Brush.verticalGradient(listOf(c.headerTop, c.headerBottom)))) {
            Row(Modifier.align(Alignment.CenterStart).padding(start = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                HeaderPlusAction(addToPlaylistEnabled, onAddToPlaylist)
                HeaderRepeatAction(repeatMode, onCycleRepeat)
            }
            Box(Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 96.dp)) {
                MarqueeText(
                    text = trackTitle, color = c.headerText, fontSize = 16.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth()
                )
            }
            Row(Modifier.align(Alignment.CenterEnd).padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                HeaderAction("音质", qualityEnabled, onQualityClick)
                if (showCoverButton) {
                    HeaderAction("封面", true, onCoverClick)
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.headerLine))
    }
}

@Composable
private fun HeaderRepeatAction(mode: RepeatMode, onClick: () -> Unit) {
    val c = LocalIpodColors.current
    Box(
        Modifier.size(34.dp).clip(RoundedCornerShape(17.dp))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        val color = if (mode == RepeatMode.OFF) c.headerText.copy(alpha = 0.72f) else c.headerText
        Canvas(Modifier.size(18.dp)) {
            val w = size.width
            val h = size.height
            val sw = 1.7.dp.toPx()
            if (mode == RepeatMode.OFF) {
                drawLine(color, Offset(w * 0.12f, h * 0.50f), Offset(w * 0.86f, h * 0.50f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.62f, h * 0.24f), Offset(w * 0.86f, h * 0.50f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.62f, h * 0.76f), Offset(w * 0.86f, h * 0.50f), strokeWidth = sw, cap = StrokeCap.Round)
            } else {
                drawLine(color, Offset(w * 0.16f, h * 0.30f), Offset(w * 0.78f, h * 0.30f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.64f, h * 0.12f), Offset(w * 0.86f, h * 0.30f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.64f, h * 0.48f), Offset(w * 0.86f, h * 0.30f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.84f, h * 0.70f), Offset(w * 0.22f, h * 0.70f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.36f, h * 0.52f), Offset(w * 0.14f, h * 0.70f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.36f, h * 0.88f), Offset(w * 0.14f, h * 0.70f), strokeWidth = sw, cap = StrokeCap.Round)
            }
        }
        if (mode == RepeatMode.ONE) {
            Text("1", color = color, fontSize = 8.sp, fontWeight = FontWeight.Bold, lineHeight = 8.sp)
        }
    }
}

@Composable
private fun HeaderPlusAction(enabled: Boolean, onClick: () -> Unit) {
    val c = LocalIpodColors.current
    Box(
        Modifier.size(34.dp).clip(RoundedCornerShape(17.dp))
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            "+",
            color = if (enabled) c.headerText else c.headerText.copy(alpha = 0.45f),
            fontSize = 24.sp,
            fontWeight = FontWeight.Light,
            lineHeight = 24.sp
        )
    }
}

@Composable
private fun HeaderAction(text: String, enabled: Boolean, onClick: () -> Unit) {
    val c = LocalIpodColors.current
    Box(
        Modifier.height(32.dp).padding(horizontal = 2.dp).clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = if (enabled) c.headerText else c.mutedText, fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun LyricsAwareProgressArea(
    vm: IpodViewModel,
    pb: PlaybackState,
    track: Track,
    onDark: Boolean,
    showLyrics: Boolean
) {
    val renderPolicy = LocalRenderPolicy.current
    val strictLowFps = renderPolicy.frameRateCap in 1..59
    val shrinkMs = when { strictLowFps -> 1; renderPolicy.lowPerformance -> 140; else -> 220 }
    val fadeInMs = when { strictLowFps -> 1; renderPolicy.lowPerformance -> 90; else -> 180 }
    val fadeOutMs = when { strictLowFps -> 1; renderPolicy.lowPerformance -> 90; else -> 200 }
    var visible by remember { mutableStateOf(true) }
    LaunchedEffect(showLyrics, track.key, pb.lyricPendingIndex, pb.lyricScrollSeq, pb.osdSeq, pb.lyrics) {
        visible = true
        if (showLyrics) {
            delay(4200L)
            visible = false
        }
    }
    val expanded = !showLyrics || visible
    androidx.compose.animation.AnimatedVisibility(
        visible = expanded,
        enter = androidx.compose.animation.expandVertically(
            animationSpec = androidx.compose.animation.core.tween(shrinkMs),
            expandFrom = Alignment.Bottom
        ) + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(fadeInMs)),
        exit = androidx.compose.animation.shrinkVertically(
            animationSpec = androidx.compose.animation.core.tween(shrinkMs),
            shrinkTowards = Alignment.Bottom
        ) + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(fadeOutMs))
    ) {
        PlayerProgressArea(vm, pb, track, onDark = onDark, enabled = expanded)
    }
}
@Composable
private fun NowPlayingScreen(vm: IpodViewModel) {
    val pb by vm.playback.collectAsState()
    val app by vm.appState.collectAsState()
    val renderPolicy = LocalRenderPolicy.current
    val c = LocalIpodColors.current
    val track = pb.current

    LaunchedEffect(pb.osdSeq) { if (pb.osd != null) { delay(1000L); vm.clearOsd(pb.osdSeq) } }

    val canLyrics = track != null && app.lyricMode != "none" && MusicProviderRegistry.capabilities(track.provider).lyrics && !track.redirectOnly
    val canAddToPlaylist = track != null && !track.redirectOnly && MusicProviderRegistry.capabilities(track.provider).addToPlaylist
    val showLyrics = track != null && pb.lyricsVisible && canLyrics
    val allowBackdrop = app.appInForeground && !app.lowPerformance
    val blurOn = showLyrics && app.lyricsBlurBackground && track != null && allowBackdrop
    val blurAlpha by animateFloatAsState(if (blurOn) 1f else 0f, tween(360), label = "lyricsBlurAlpha")
    val coverScale by animateFloatAsState(if (blurOn) 1f else 0.68f, tween(440), label = "lyricsBlurScale")

    Box(Modifier.fillMaxSize()) {
        if (track != null && blurAlpha > 0.001f) {
            if (allowBackdrop) {
                val bg = rememberTrackArtwork(track)
                val backdrop = rememberBlurredBackdrop(track, bg, app.customImageVersion)
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        alpha = blurAlpha
                        scaleX = coverScale
                        scaleY = coverScale
                    }
                ) {
                    if (backdrop != null) {
                        Image(
                            bitmap = backdrop.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(
                            Modifier.fillMaxSize().background(
                                Brush.verticalGradient(listOf(Color(0xFF343840), Color(0xFF181A1F)))
                            )
                        )
                    }
                }
            }
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.52f * blurAlpha)))
        }

        Column(Modifier.fillMaxSize()) {
            NowPlayingHeader(
                qualityEnabled = track != null && !track.redirectOnly,
                showCoverButton = showLyrics,
                addToPlaylistEnabled = canAddToPlaylist,
                repeatMode = pb.repeat,
                onAddToPlaylist = vm::openAddToPlaylist,
                onCycleRepeat = vm::cycleRepeatMode,
                onQualityClick = vm::openQualityScreen,
                onCoverClick = vm::toggleLyricsView,
            trackTitle = track?.title?.takeIf { it.isNotBlank() } ?: "正在播放"
            )

            if (track == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("没有正在播放的歌曲", color = c.subText, fontSize = 14.sp)
                }
            } else if (track.redirectOnly) {
                RedirectNowPlaying(vm, track)
            } else {
                val current = track
                AnimatedContent(
                    targetState = showLyrics,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    transitionSpec = {
                        if (app.frameRateCap in 1..59) {
                            fadeIn(tween(1)) togetherWith fadeOut(tween(1))
                        } else if (app.lowPerformance || !renderPolicy.allowDecorativeMotion) {
                            fadeIn(tween(130)) togetherWith fadeOut(tween(100))
                        } else if (targetState) {
                            val exitScale = if (app.lyricsBlurBackground) 1.24f else 0.80f
                            (fadeIn(tween(340)) + slideInVertically(tween(340)) { h -> h / 16 }) togetherWith
                                (fadeOut(tween(220)) + scaleOut(tween(360), targetScale = exitScale))
                        } else {
                            val enterScale = if (app.lyricsBlurBackground) 0.84f else 0.62f
                            (fadeIn(tween(320)) + scaleIn(tween(360), initialScale = enterScale)) togetherWith
                                (fadeOut(tween(280)) + scaleOut(tween(280), targetScale = 1.10f))
                        }
                    },
                    label = "NowPlayingContent"
                ) { lyricsMode ->
                    if (lyricsMode) {
                        LyricsPanel(
                            vm, pb, app.lyricFontSize, app.lyricMode,
                            darkBackground = blurOn,
                            translationEnabled = app.lyricTranslation,
                            romanizationEnabled = app.lyricRomanization,
                            extraFontSize = app.lyricExtraFontSize,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        CoverInfoRow(
                            current,
                            Modifier.fillMaxSize(),
                            onAlbumClick = { vm.openAlbumFromTrack(current) },
                            onArtistClick = { vm.openArtistFromTrack(current) },
                            onCoverClick = if (canLyrics) vm::toggleLyricsView else null,
                            reflection = app.coverReflection && allowBackdrop,
                            layout = app.coverLayout
                        )
                    }
                }

                LyricsAwareProgressArea(vm, pb, current, blurOn, showLyrics)
            }
        }

        pb.osd?.let { osd ->
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 84.dp).clip(RoundedCornerShape(16.dp)).background(c.popupBg).padding(horizontal = 12.dp, vertical = 6.dp)) {
                Text(osd, color = c.popupText, fontSize = 12.sp, maxLines = 1)
            }
        }


    }
}


@Composable
private fun QualityDialog(track: Track, current: String, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    val c = LocalIpodColors.current
    val options = qualityOptionsFor(track.provider)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .background(c.screenTop).border(1.dp, c.deviceBorder, RoundedCornerShape(14.dp)).padding(14.dp)
        ) {
            Text("音质 · ${track.provider.label}", color = c.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            if (options.isEmpty()) {
                Text("当前来源使用原文件，不支持音质切换", color = c.subText, fontSize = 12.sp)
            } else {
                options.forEach { q ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                onSelect(q.key); onDismiss()
                            }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(q.label, color = c.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(q.desc, color = c.subText, fontSize = 11.sp)
                        }
                        if (current == q.key) Text("✓", color = c.check, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text("切换后会按当前进度重新加载", color = c.mutedText, fontSize = 10.sp)
            }
        }
    }
}

@Composable
private fun PlaylistPickerPanel(
    providerLabel: String,
    loading: Boolean,
    playlists: List<PlaylistInfo>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val c = LocalIpodColors.current
    Box(
        Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = 0.28f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.fillMaxWidth()
                .padding(horizontal = 18.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Brush.verticalGradient(listOf(c.screenTop, c.screenBottom)))
                .border(1.dp, c.deviceBorder, RoundedCornerShape(12.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(12.dp)
        ) {
            Text("添加到歌单 · $providerLabel", color = c.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            when {
                loading -> Text("加载中…", color = c.subText, fontSize = 12.sp)
                playlists.isEmpty() -> Text("没有可用歌单", color = c.subText, fontSize = 12.sp)
                else -> Column(
                    Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState())
                ) {
                    playlists.forEach { p ->
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { onPick(p.id) }
                                )
                                .padding(horizontal = 6.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(p.title, color = c.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (p.subtitle.isNotBlank()) {
                                    Text(p.subtitle, color = c.subText, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Text("添加", color = c.check, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                CompactAction("取消", true) { onDismiss() }
            }
        }
    }
}

@Composable
private fun CoverArtwork(
    track: Track,
    modifier: Modifier = Modifier,
    corner: Dp = 6.dp,
    onClick: (() -> Unit)? = null
) {
    val bitmap = rememberTrackArtwork(track)
    val shape = RoundedCornerShape(corner)
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .shadow(14.dp, shape, clip = false)
            .clip(shape)
            .then(
                if (onClick != null) Modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick)
                else Modifier
            )
            .background(Brush.linearGradient(listOf(Color(0xFF2A2D33), Color(0xFF15171B))))
    ) {
        if (bitmap != null) {
            Image(bitmap = bitmap.asImageBitmap(), contentDescription = track.title,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            CoverArt(track.key, Modifier.fillMaxSize())
        }
        Box(Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.14f), Color.Transparent, Color.Black.copy(alpha = 0.18f)))
        ))
        Box(Modifier.fillMaxSize().border(1.dp, Color.White.copy(alpha = 0.25f), shape))
    }
}

@Composable
private fun CoverArtWithReflection(
    track: Track,
    artwork: android.graphics.Bitmap?,
    coverSize: androidx.compose.ui.unit.Dp,
    reflection: Boolean,
    onCoverClick: (() -> Unit)?
) {
    val renderPolicy = LocalRenderPolicy.current
    val reflectionFactor by animateFloatAsState(
        targetValue = if (reflection) 1f else 0f,
        animationSpec = if (renderPolicy.allowDecorativeMotion) tween(360) else snap(),
        label = "coverReflectionSwitch"
    )
    val reflectionEnter = remember(track.key) { Animatable(0f) }
    LaunchedEffect(track.key, reflection, renderPolicy.allowDecorativeMotion) {
        when {
            !reflection -> reflectionEnter.snapTo(0f)
            renderPolicy.allowDecorativeMotion -> reflectionEnter.animateTo(1f, tween(320))
            else -> reflectionEnter.snapTo(1f)
        }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier.size(coverSize)
                .shadow(8.dp, RoundedCornerShape(10.dp), clip = false)
                .clip(RoundedCornerShape(10.dp))
                .then(
                    if (onCoverClick != null) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onCoverClick.invoke() }
                        )
                    } else Modifier
                )
        ) {
            if (artwork != null) {
                Image(
                    bitmap = artwork.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                CoverArt(track.key, Modifier.fillMaxSize())
            }
        }
        val shown = reflectionFactor * reflectionEnter.value
        val reflHeight = coverSize * 0.20f * shown
        if (shown > 0.01f) {
            Box(
                modifier = Modifier
                    .width(coverSize)
                    .height(reflHeight)
                    .clip(RoundedCornerShape(10.dp))
                    .graphicsLayer {
                        alpha = 0.22f * shown
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color.Black, Color.Transparent),
                                startY = 0f,
                                endY = size.height
                            ),
                            blendMode = BlendMode.DstIn
                        )
                    }
            ) {
                Box(
                    modifier = Modifier
                        .requiredSize(coverSize)
                        .graphicsLayer { scaleY = -1f }
                ) {
                    if (artwork != null) {
                        Image(
                            bitmap = artwork.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        CoverArt(track.key, Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}
@Composable
private fun CoverInfoRow(
    track: Track,
    modifier: Modifier = Modifier,
    onAlbumClick: (() -> Unit)? = null,
    onArtistClick: (() -> Unit)? = null,
    onCoverClick: (() -> Unit)? = null,
    reflection: Boolean = true,
    layout: String = "horizontal"
) {
    val c = LocalIpodColors.current
    val artwork = rememberTrackArtwork(track)
    BoxWithConstraints(modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        if (layout == "horizontal") {
            val coverSize = minOf(maxHeight * 0.62f, maxWidth * 0.42f)
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CoverArtWithReflection(track, artwork, coverSize, reflection, onCoverClick)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                    Text(
                        track.title,
                        color = c.text,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    val album = track.album
                    if (!album.isNullOrBlank() && onAlbumClick != null) {
                        Text(
                            album,
                            color = c.subText,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { onAlbumClick.invoke() }
                            ).padding(vertical = 2.dp)
                        )
                    }
                    Text(
                        track.artist,
                        color = c.subText,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.then(
                            if (onArtistClick != null) {
                                Modifier.clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { onArtistClick.invoke() }
                                )
                            } else Modifier
                        ).padding(vertical = 2.dp)
                    )
                }
            }
        } else {
            val coverSize = minOf(maxWidth * 0.58f, maxHeight * 0.46f)
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                CoverArtWithReflection(track, artwork, coverSize, reflection, onCoverClick)
                Spacer(Modifier.height(8.dp))
                Text(
                    track.title,
                    color = c.text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    val album = track.album
                    if (!album.isNullOrBlank() && onAlbumClick != null) {
                        Text(
                            album,
                            color = c.subText,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { onAlbumClick.invoke() }
                            ).padding(horizontal = 2.dp)
                        )
                        Text(" · ", color = c.mutedText, fontSize = 11.sp)
                    }
                    Text(
                        track.artist,
                        color = c.subText,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.then(
                            if (onArtistClick != null) {
                                Modifier.clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { onArtistClick.invoke() }
                                )
                            } else Modifier
                        ).padding(horizontal = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RedirectNowPlaying(vm: IpodViewModel, track: Track) {
    val c = LocalIpodColors.current
    Column(Modifier.fillMaxSize()) {
        CoverInfoRow(track, Modifier.fillMaxWidth().weight(1f))
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("此内容由 Apple Music 提供，应用内仅做跳转", color = c.mutedText, fontSize = 12.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(Brush.verticalGradient(c.selection))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = { vm.openAppleRedirect() })
                .padding(horizontal = 14.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("在 Apple Music 中打开", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("↗", color = Color.White, fontSize = 17.sp)
            }
        }
    }
}

@Composable
private fun PlayerProgressArea(vm: IpodViewModel, pb: PlaybackState, track: Track, onDark: Boolean = false, enabled: Boolean = true) {
    val duration = if (pb.durationMs > 0) pb.durationMs else track.durationSec * 1000L
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 4.dp)) {
        DraggableProgress(vm.positionMs, duration, vm::seekTo, onDark = onDark, enabled = enabled)
        TimeRow(vm.positionMs, duration, onDark = onDark)
    }
}

@Composable
private fun TimeRow(positionFlow: StateFlow<Long>, durationMs: Long, onDark: Boolean = false) {
    val c = LocalIpodColors.current
    val pos by positionFlow.collectAsState()
    val textColor = if (onDark) Color.White.copy(alpha = 0.86f) else c.subText
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(formatTime(pos), color = textColor, fontSize = 12.sp)
        Text("-" + formatTime((durationMs - pos).coerceAtLeast(0L)), color = textColor, fontSize = 12.sp)
    }
}

@Composable
private fun DraggableProgress(
    positionFlow: StateFlow<Long>,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onDark: Boolean = false,
    enabled: Boolean = true
) {
    val c = LocalIpodColors.current
    val position by positionFlow.collectAsState()
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val fraction = dragFraction ?: if (durationMs > 0) (position.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    Box(modifier.fillMaxWidth().height(28.dp).pointerInput(durationMs, enabled) {
        if (!enabled) return@pointerInput
        val width = size.width.toFloat(); if (durationMs <= 0L || width <= 0f) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var f = (down.position.x / width).coerceIn(0f, 1f); dragFraction = f; down.consume()
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                f = (change.position.x / width).coerceIn(0f, 1f); dragFraction = f
                if (!change.pressed) { onSeek((f * durationMs).toLong()); change.consume(); break }
                change.consume()
            }
            dragFraction = null
        }
    }) {
        Canvas(Modifier.fillMaxSize()) {
            val cy = size.height / 2f; val th = 3.dp.toPx(); val r = th / 2f; val fw = size.width * fraction
            val trackColor = if (onDark) Color.White.copy(alpha = 0.32f) else c.progressTrack.copy(alpha = 0.55f)
            drawRoundRect(color = trackColor, topLeft = Offset(0f, cy - r), size = Size(size.width, th), cornerRadius = CornerRadius(r, r))
            if (fw > 0f) drawRoundRect(brush = Brush.horizontalGradient(c.progressFill), topLeft = Offset(0f, cy - r), size = Size(fw, th), cornerRadius = CornerRadius(r, r))
            val tr = 6.dp.toPx(); val tx = fw.coerceIn(tr, size.width - tr)
            val thumbColor = if (onDark) Color.White else c.text
            val thumbInner = if (onDark) Color(0xFF444444) else c.screenTop
            drawCircle(thumbColor, tr, Offset(tx, cy)); drawCircle(thumbInner, tr * 0.55f, Offset(tx, cy))
        }
    }
}

@Composable
private fun LyricsPanel(
    vm: IpodViewModel,
    pb: PlaybackState,
    fontSize: Int,
    mode: String,
    darkBackground: Boolean,
    translationEnabled: Boolean,
    romanizationEnabled: Boolean,
    extraFontSize: Int,
    modifier: Modifier = Modifier
) {
    val c = LocalIpodColors.current
    val renderPolicy = LocalRenderPolicy.current
    if (mode == "none") {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("无歌词模式", color = if (darkBackground) Color.White.copy(alpha = 0.8f) else c.subText, fontSize = 14.sp)
        }
        return
    }
    if (pb.lyricsLoading) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("歌词加载中…", color = if (darkBackground) Color.White.copy(alpha = 0.8f) else c.subText, fontSize = 14.sp)
        }
        return
    }
    if (pb.lyrics.isEmpty()) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("暂无歌词", color = if (darkBackground) Color.White.copy(alpha = 0.8f) else c.subText, fontSize = 14.sp)
        }
        return
    }
    val density = LocalDensity.current
    val active = pb.activeLyricIndex.coerceIn(0, pb.lyrics.lastIndex)
    val pending = pb.lyricPendingIndex
    val hasPending = pending in pb.lyrics.indices
    val targetIndex = (if (hasPending) pending else active).coerceIn(0, pb.lyrics.lastIndex)

    val textColor = if (darkBackground) Color.White else c.text
    val baseColor = if (darkBackground) Color.White.copy(alpha = 0.50f) else c.mutedText.copy(alpha = 0.90f)
    val highlightColor = textColor
    val hintAlpha by animateFloatAsState(
        if (hasPending) 1f else 0f,
        if (renderPolicy.allowDecorativeMotion) tween(200) else snap(),
        label = "lyricAnchorHint"
    )
    val hintColor = if (darkBackground) Color.White else c.text
    val rowGap = (fontSize * 0.55f).coerceIn(10f, 24f).dp
    val gapPx = with(density) { rowGap.toPx() }
    val hintHalfPx = with(density) { 11.dp.toPx() }

    val listKey = pb.lyrics
    val holder = remember(listKey) { LyricAnchorHolder() }
    val anchor = remember(listKey) { Animatable(0f) }
    var initialized by remember(listKey) { mutableStateOf(false) }
    var dragOffset by remember(listKey) { mutableStateOf(0f) }
    var dragging by remember(listKey) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val showExtras = translationEnabled || romanizationEnabled
    var extrasShown by remember(listKey) { mutableStateOf(false) }
    LaunchedEffect(listKey, showExtras) {
        if (showExtras) {
            withFrameNanos { }
            extrasShown = true
        } else {
            extrasShown = false
        }
    }
    val extrasAlpha by animateFloatAsState(
        targetValue = if (showExtras && extrasShown && !dragging) 1f else 0f,
        animationSpec = if (renderPolicy.allowDecorativeMotion) tween(220, easing = FastOutSlowInEasing) else snap(),
        label = "lyricExtrasReveal"
    )

    BoxWithConstraints(
        modifier.fillMaxSize().clipToBounds().pointerInput(listKey) {
            detectVerticalDragGestures(
                onDragStart = {
                    dragging = true
                    scope.launch { try { anchor.stop() } catch (_: Exception) { } }
                },
                onVerticalDrag = { change, dragAmount ->
                    change.consume()
                    dragOffset += dragAmount
                },
                onDragEnd = {
                    dragging = false
                    val eff = anchor.value - dragOffset
                    var nearest = targetIndex
                    var best = Float.MAX_VALUE
                    val centers = holder.centers
                    for (i in centers.indices) {
                        val d = abs(centers[i] - eff)
                        if (d < best) { best = d; nearest = i }
                    }
                    scope.launch {
                        anchor.snapTo(eff)
                        dragOffset = 0f
                        if (nearest in pb.lyrics.indices) vm.onLyricManualAnchor(nearest)
                    }
                },
                onDragCancel = {
                    dragging = false
                    val eff = anchor.value - dragOffset
                    scope.launch {
                        anchor.snapTo(eff)
                        dragOffset = 0f
                    }
                }
            )
        }
    ) {
        val viewportPx = constraints.maxHeight.toFloat()
var baselineLock by remember { mutableStateOf<Float?>(null) }
LaunchedEffect(viewportPx) { if (baselineLock == null && viewportPx > 0f) baselineLock = viewportPx * 0.42f }
val anchorScreenY = baselineLock ?: (viewportPx * 0.42f)

        Layout(
            modifier = Modifier.fillMaxSize().graphicsLayer {
                alpha = if (initialized) 1f else 0f
                translationY = anchorScreenY - (anchor.value - dragOffset)
            },
            content = {
                pb.lyrics.forEachIndexed { index, line ->
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        if (index == active) {
                            ActiveLyricLine(
                                line, vm.positionMs, fontSize, mode == "word",
                                baseColor, highlightColor,
                                translationEnabled = translationEnabled,
                                romanizationEnabled = romanizationEnabled,
                                extraFontSize = extraFontSize,
                                extrasAlpha = extrasAlpha,
                                onClick = { vm.seekTo(line.startMs) }
                            )
                        } else {
                            StaticLyricLine(
                                text = line.text,
                                translation = line.translation,
                                romanization = line.romanization,
                                past = index < active,
                                fontSize = fontSize,
                                color = textColor,
                                translationEnabled = translationEnabled,
                                romanizationEnabled = romanizationEnabled,
                                extraFontSize = extraFontSize,
                                extrasAlpha = extrasAlpha,
                                onClick = { vm.seekTo(line.startMs) }
                            )
                        }
                    }
                }
            }
        ) { measurables, layoutConstraints ->
            val width = layoutConstraints.maxWidth
            val childConstraints = Constraints(minWidth = width, maxWidth = width)
            val placeables = measurables.map { it.measure(childConstraints) }
            val n = placeables.size
            val tops = FloatArray(n)
            val centers = FloatArray(n)
            var y = 0f
            for (i in 0 until n) {
                tops[i] = y
                centers[i] = y + placeables[i].height / 2f
                y += placeables[i].height + gapPx
            }
            holder.centers = centers
            if (targetIndex in 0 until n) {
                holder.targetIndex = targetIndex
                holder.targetCenter = centers[targetIndex]
            }
            val height = if (layoutConstraints.hasBoundedHeight) layoutConstraints.maxHeight else layoutConstraints.minHeight
            layout(width, height) {
                for (i in 0 until n) {
                    placeables[i].placeRelative(0, tops[i].roundToInt())
                }
            }
        }

        LaunchedEffect(targetIndex, pb.lyrics) {
            var attempts = 0
            while (holder.targetIndex != targetIndex && attempts < 4) {
                withFrameNanos { }
                attempts++
            }
            val target = if (holder.targetIndex == targetIndex) holder.targetCenter
                else holder.centers.getOrNull(targetIndex) ?: return@LaunchedEffect
            if (!initialized) {
                anchor.snapTo(target)
                initialized = true
            } else if (!dragging) {
                val currentLine = pb.lyrics.getOrNull(targetIndex)
                val nextStart = pb.lyrics.getOrNull(targetIndex + 1)?.startMs
                val intervalMs = if (currentLine != null && nextStart != null) nextStart - currentLine.startMs else 0L
                val fastPassage = intervalMs in 1L..650L
                val spec: AnimationSpec<Float> = when {
                    hasPending -> tween(if (fastPassage) 100 else 190, easing = FastOutSlowInEasing)
                    renderPolicy.lowPerformance -> tween(if (fastPassage) 80 else 140, easing = FastOutSlowInEasing)
                    !renderPolicy.allowDecorativeMotion -> snap()
                    fastPassage -> tween(90, easing = FastOutSlowInEasing)
                    else -> spring(dampingRatio = 0.86f, stiffness = 280f)
                }
                anchor.animateTo(target, spec)
            }
        }

        if (hintAlpha > 0.01f) {
            Box(
                Modifier.align(Alignment.TopEnd)
                    .offset { IntOffset(0, (anchorScreenY - hintHalfPx).roundToInt()) }
                    .padding(end = 7.dp)
                    .width(2.5.dp).height(22.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(hintColor.copy(alpha = 0.15f * hintAlpha))
            )
        }
    }
}

private class LyricAnchorHolder {
    var centers: FloatArray = FloatArray(0)
    var targetIndex: Int = -1
    var targetCenter: Float = 0f
}

@Composable
private fun ActiveLyricLine(
    line: LyricLine,
    positionFlow: StateFlow<Long>,
    fontSize: Int,
    wordMode: Boolean,
    baseColor: Color,
    highlightColor: Color,
    translationEnabled: Boolean,
    romanizationEnabled: Boolean,
    extraFontSize: Int,
    extrasAlpha: Float,
    onClick: () -> Unit
) {
    val pos by positionFlow.collectAsState()
    val annotated = remember(line, pos, wordMode, baseColor, highlightColor) {
        buildKaraoke(line, pos, baseColor, highlightColor, wordMode)
    }
    Column(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 2.dp)
    ) {
        Text(
            annotated, fontSize = fontSize.sp, lineHeight = (fontSize * 1.38f).sp, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Start,
            modifier = Modifier.fillMaxWidth()
        )
        if (translationEnabled || romanizationEnabled) {
            LyricExtrasBlock(
                translation = if (translationEnabled) line.translation else "",
                romanization = if (romanizationEnabled) line.romanization else "",
                fontSize = extraFontSize,
                translationColor = highlightColor.copy(alpha = 0.74f),
                romanizationColor = highlightColor.copy(alpha = 0.62f),
                contentAlpha = extrasAlpha
            )
        }
    }
}

@Composable
private fun StaticLyricLine(
    text: String,
    translation: String,
    romanization: String,
    past: Boolean,
    fontSize: Int,
    color: Color,
    translationEnabled: Boolean,
    romanizationEnabled: Boolean,
    extraFontSize: Int,
    extrasAlpha: Float,
    onClick: () -> Unit
) {
    val size = (fontSize - 2).coerceAtLeast(12)
    val lineAlpha = if (past) 0.35f else 0.62f
    Column(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 2.dp)
    ) {
        Text(
            text,
            color = color.copy(alpha = lineAlpha),
            fontSize = size.sp,
            lineHeight = (size * 1.38f).sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Start,
            modifier = Modifier.fillMaxWidth()
        )
        if (translationEnabled || romanizationEnabled) {
            LyricExtrasBlock(
                translation = if (translationEnabled) translation else "",
                romanization = if (romanizationEnabled) romanization else "",
                fontSize = extraFontSize,
                translationColor = color.copy(alpha = lineAlpha * 0.92f),
                romanizationColor = color.copy(alpha = lineAlpha * 0.82f),
                contentAlpha = extrasAlpha
            )
        }
    }
}

@Composable
private fun LyricExtrasBlock(
    translation: String,
    romanization: String,
    fontSize: Int,
    translationColor: Color,
    romanizationColor: Color,
    contentAlpha: Float
) {
    val showTranslation = translation.isNotBlank()
    val showRomanization = romanization.isNotBlank()
    if (!showTranslation && !showRomanization) return
    Column(
        Modifier.fillMaxWidth()
            .graphicsLayer {
                alpha = contentAlpha
                translationY = (1f - contentAlpha) * -4.dp.toPx()
            }
            .padding(top = 1.dp)
    ) {
        if (showRomanization) {
            Text(
                romanization,
                color = romanizationColor,
                fontSize = fontSize.sp,
                lineHeight = (fontSize * 1.38f).sp,
                fontWeight = FontWeight.Normal,
                textAlign = TextAlign.Start,
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (showTranslation) {
            Text(
                translation,
                color = translationColor,
                fontSize = fontSize.sp,
                lineHeight = (fontSize * 1.38f).sp,
                fontWeight = FontWeight.Normal,
                textAlign = TextAlign.Start,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun buildKaraoke(
    line: LyricLine,
    position: Long,
    base: Color,
    highlight: Color,
    wordMode: Boolean
): AnnotatedString {
    // 只有真实逐字时间戳才做逐字渐变；LRC / 无逐字数据的行自动走整行高亮，绝不把整行当成一个长词去均分。
    if (wordMode && line.wordTimed && line.words.isNotEmpty()) {
        return buildAnnotatedString {
            line.words.forEach { w ->
                val dur = (w.endMs - w.startMs).coerceAtLeast(1L)
                val frac = ((position - w.startMs).toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                val color = lerp(base, highlight, frac)
                withStyle(SpanStyle(color = color)) { append(w.text) }
            }
        }
    }
    val lit = position >= line.startMs
    return buildAnnotatedString {
        withStyle(SpanStyle(color = if (lit) highlight else base)) { append(line.text) }
    }
}

private data class CoverPalette(val bg1: Color, val bg2: Color, val ink: Color, val accent: Color, val paper: Color)
private val coverPalettes = listOf(
    CoverPalette(Color(0xFFE7D8C4), Color(0xFFD5C2AA), Color(0xFF2A2724), Color(0xFFC45B36), Color(0xFFF8F0E3)),
    CoverPalette(Color(0xFFC4D3D0), Color(0xFFA9C0BC), Color(0xFF224144), Color(0xFFE6D2A4), Color(0xFFF6F2E9)),
    CoverPalette(Color(0xFFD9DFE1), Color(0xFFBDC8CC), Color(0xFF33424A), Color(0xFFA7B2B8), Color(0xFFF6F2EA)),
    CoverPalette(Color(0xFFE8DED0), Color(0xFFD4C4AF), Color(0xFF33424A), Color(0xFFC56B43), Color(0xFFF7EFE3)),
    CoverPalette(Color(0xFF1E2735), Color(0xFF111824), Color(0xFF0E141D), Color(0xFFE8B96C), Color(0xFFE9E1D1)),
    CoverPalette(Color(0xFFADC4D4), Color(0xFF8FADBF), Color(0xFF26435B), Color(0xFFF2E2BE), Color(0xFFF7F3EB)),
    CoverPalette(Color(0xFFE3A66D), Color(0xFFD18A50), Color(0xFF68331F), Color(0xFFF3DDBD), Color(0xFFF9EFE0)),
    CoverPalette(Color(0xFFD4CEC4), Color(0xFFBCB5A9), Color(0xFF3A3D3B), Color(0xFFBF6843), Color(0xFFF4EFE6))
)

@Composable
private fun CoverArt(seed: String, modifier: Modifier = Modifier) {
    val c = LocalIpodColors.current
    val context = LocalContext.current
    val path = remember(seed) { CustomImageStore.pickForSeed(context, CustomImageStore.COVER, seed)?.absolutePath }
    val bmp = remember(path) { decodeLocalImage(path, 700) }
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = null,
            modifier = modifier,
            contentScale = ContentScale.Crop
        )
    } else {
        Box(
            modifier = modifier.background(
                Brush.verticalGradient(listOf(c.wheelTop.copy(alpha = 0.55f), c.wheelBottom.copy(alpha = 0.55f)))
            ),
            contentAlignment = Alignment.Center
        ) {
            Text("♪", color = c.mutedText.copy(alpha = 0.65f), fontSize = 22.sp)
        }
    }
}


private enum class WheelPress { CENTER, TOP, RIGHT, BOTTOM, LEFT }

@Composable
private fun ClickWheel(modifier: Modifier = Modifier, haptics: Boolean, onCenter: () -> Unit, onSector: (WheelSector) -> Unit, onRotate: (Int, Int) -> Unit, showLabels: Boolean = true, onMenuLongPress: () -> Unit = {}) {
    val c = LocalIpodColors.current
    val view = LocalView.current
    val density = LocalDensity.current
    var pressed by remember { mutableStateOf<WheelPress?>(null) }
    val curCenter by rememberUpdatedState(onCenter)
    val curSector by rememberUpdatedState(onSector)
    val curRotate by rememberUpdatedState(onRotate)
    val curMenuLongPress by rememberUpdatedState(onMenuLongPress)
    val curHaptics by rememberUpdatedState(haptics)
    val gestureScope = rememberCoroutineScope()

    BoxWithConstraints(
        modifier = modifier.shadow(10.dp, CircleShape, clip = false).pointerInput(Unit) {
            val sizePx = size; if (sizePx.width <= 0 || sizePx.height <= 0) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val w = sizePx.width.toFloat(); val h = sizePx.height.toFloat()
                val center = Offset(w / 2f, h / 2f); val radius = minOf(w, h) / 2f
                val delta = down.position - center; val dist = delta.getDistance()
                if (dist > radius * 1.02f) return@awaitEachGesture
                val centerZone = dist <= radius * 0.51f
                val startAngle = angleDeg(delta)
                val tapPress = if (centerZone) WheelPress.CENTER else sectorOf(startAngle)
                var lastAngle = startAngle; var acc = 0f; var totalAbs = 0f; var moved = false
                var longPressFired = false
                pressed = tapPress; down.consume()
                val longPressJob = if (tapPress == WheelPress.TOP) gestureScope.launch {
                    delay(3500L)
                    if (!moved && !longPressFired) {
                        longPressFired = true
                        curMenuLongPress()
                        if (curHaptics) performHaptic(view, true)
                    }
                } else null
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (!moved && !longPressFired) {
                                    if (centerZone) curCenter() else curSector(when (tapPress) {
                                        WheelPress.TOP -> WheelSector.MENU; WheelPress.LEFT -> WheelSector.PREV
                                        WheelPress.RIGHT -> WheelSector.NEXT; WheelPress.BOTTOM -> WheelSector.PLAY
                                        WheelPress.CENTER -> WheelSector.PLAY
                                    })
                                    if (curHaptics) performHaptic(view, true)
                                }
                                break
                            }
                            if (longPressFired) {
                                change.consume()
                                continue
                            }
                            if (centerZone) {
                                if ((change.position - down.position).getDistance() > 12f) {
                                    moved = true; pressed = null; longPressJob?.cancel()
                                }
                            } else {
                                val angle = angleDeg(change.position - center)
                                var d = angle - lastAngle
                                while (d > 180f) d -= 360f
                                while (d < -180f) d += 360f
                                lastAngle = angle; acc += d; totalAbs += abs(d)
                                if (!moved && totalAbs > 10f) { moved = true; pressed = null; longPressJob?.cancel() }
                                if (abs(acc) >= 30f) {
                                    moved = true; pressed = null; longPressJob?.cancel()
                                    val steps = (acc / 30f).toInt(); acc -= steps * 30f
                                    if (steps != 0) {
                                        curRotate(if (steps > 0) 1 else -1, abs(steps))
                                        if (curHaptics) performHaptic(view, false)
                                    }
                                }
                            }
                            change.consume()
                        }
                    } finally {
                        longPressJob?.cancel()
                    }
                pressed = null
            }
        },
        contentAlignment = Alignment.Center
    ) {
        val menuFontSize = with(density) { (this@BoxWithConstraints.maxWidth * 0.062f).toSp() }
        val glyphW = this@BoxWithConstraints.maxWidth * 0.15f
        val glyphH = glyphW * 0.54f

        Canvas(Modifier.fillMaxSize()) {
            val radius = minOf(size.width, size.height) / 2f
            val center = Offset(size.width / 2f, size.height / 2f)
            val innerRadius = radius * 0.52f
            drawCircle(brush = Brush.verticalGradient(listOf(c.wheelTop, c.wheelMid, c.wheelMid, c.wheelBottom)), radius = radius, center = center)
            drawCircle(c.wheelEdge, radius, center, style = Stroke(radius * 0.012f))
            drawCircle(Color.White.copy(alpha = 0.35f), radius * 0.965f, center, style = Stroke(radius * 0.006f))
            drawCircle(brush = Brush.radialGradient(listOf(c.centerTop, c.centerMid, c.centerBottom), Offset(size.width * 0.38f, size.height * 0.30f), radius * 0.9f), radius = innerRadius, center = center)
            drawCircle(Color.Black.copy(alpha = 0.25f), innerRadius, center, style = Stroke(radius * 0.012f))
            drawCircle(Color.White.copy(alpha = 0.32f), innerRadius * 0.92f, center, style = Stroke(radius * 0.006f))
            when (pressed) {
                WheelPress.CENTER -> drawCircle(c.wheelPress, innerRadius * 0.95f, center)
                WheelPress.TOP, WheelPress.RIGHT, WheelPress.BOTTOM, WheelPress.LEFT ->
                    drawCircle(c.wheelPress, (radius + innerRadius) / 2f, center, style = Stroke((radius - innerRadius) * 0.9f))
                null -> Unit
            }
        }
        if (showLabels) {
        Text("MENU", color = if (pressed == WheelPress.TOP) c.wheelLabelActive else c.wheelLabel, fontSize = menuFontSize,
            fontWeight = FontWeight.ExtraBold, modifier = Modifier.align(Alignment.TopCenter).padding(top = this@BoxWithConstraints.maxWidth * 0.10f))
        WheelGlyph(0, if (pressed == WheelPress.LEFT) c.wheelLabelActive else c.wheelLabel, Modifier.align(Alignment.CenterStart).padding(start = this@BoxWithConstraints.maxWidth * 0.075f).size(glyphW, glyphH)) 
        WheelGlyph(1, if (pressed == WheelPress.RIGHT) c.wheelLabelActive else c.wheelLabel, Modifier.align(Alignment.CenterEnd).padding(end = this@BoxWithConstraints.maxWidth * 0.075f).size(glyphW, glyphH))
        WheelGlyph(2, if (pressed == WheelPress.BOTTOM) c.wheelLabelActive else c.wheelLabel, Modifier.align(Alignment.BottomCenter).padding(bottom = this@BoxWithConstraints.maxWidth * 0.10f).size(glyphW, glyphH))
        }
    }
}

@Composable
private fun WheelGlyph(type: Int, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val sx = size.width / 30f
        val sy = size.height / 16f
        when (type) {
            0 -> {
                drawRect(color, Offset(1.6f * sx, 2f * sy), Size(2.2f * sx, 12f * sy))
                val p1 = Path().apply {
                    moveTo(5.8f * sx, 8f * sy)
                    lineTo(14.8f * sx, 2.2f * sy)
                    lineTo(14.8f * sx, 13.8f * sy)
                    close()
                }
                drawPath(p1, color)
                val p2 = Path().apply {
                    moveTo(15.4f * sx, 8f * sy)
                    lineTo(24.4f * sx, 2.2f * sy)
                    lineTo(24.4f * sx, 13.8f * sy)
                    close()
                }
                drawPath(p2, color)
            }
            1 -> {
                val p1 = Path().apply {
                    moveTo(14.6f * sx, 8f * sy)
                    lineTo(5.6f * sx, 2.2f * sy)
                    lineTo(5.6f * sx, 13.8f * sy)
                    close()
                }
                drawPath(p1, color)
                val p2 = Path().apply {
                    moveTo(24.2f * sx, 8f * sy)
                    lineTo(15.2f * sx, 2.2f * sy)
                    lineTo(15.2f * sx, 13.8f * sy)
                    close()
                }
                drawPath(p2, color)
                drawRect(color, Offset(26.2f * sx, 2f * sy), Size(2.2f * sx, 12f * sy))
            }
            else -> {
                val p = Path().apply {
                    moveTo(4.4f * sx, 2.4f * sy)
                    lineTo(13.4f * sx, 8f * sy)
                    lineTo(4.4f * sx, 13.6f * sy)
                    close()
                }
                drawPath(p, color)
                drawRect(color, Offset(16.6f * sx, 2.5f * sy), Size(2.6f * sx, 11f * sy))
                drawRect(color, Offset(21.6f * sx, 2.5f * sy), Size(2.6f * sx, 11f * sy))
            }
        }
    }
}

private fun angleDeg(offset: Offset): Float = Math.toDegrees(atan2(offset.y, offset.x).toDouble()).toFloat()
private fun sectorOf(angle: Float): WheelPress = when {
    angle >= -45f && angle < 45f -> WheelPress.RIGHT
    angle >= 45f && angle < 135f -> WheelPress.BOTTOM
    angle >= 135f || angle < -135f -> WheelPress.LEFT
    else -> WheelPress.TOP
}

private const val WEB_LOGIN_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

private fun loginUrlFor(provider: ProviderId): String = when (provider) {
    ProviderId.NETEASE -> "https://music.163.com/#/login"
    ProviderId.QQ -> "https://y.qq.com/"
    ProviderId.KUGOU -> "https://www.kugou.com/"
    else -> "about:blank"
}

private fun providerCookieUrls(provider: ProviderId): List<String> = when (provider) {
    ProviderId.NETEASE -> listOf(
        "https://music.163.com",
        "https://m.music.163.com",
        "https://interface.music.163.com",
        "https://music.163.com/api/"
    )
    ProviderId.QQ -> listOf(
        "https://y.qq.com",
        "https://m.y.qq.com",
        "https://u.y.qq.com",
        "https://c.y.qq.com",
        "https://ptlogin2.qq.com"
    )
    ProviderId.KUGOU -> listOf(
        "https://www.kugou.com",
        "https://m.kugou.com",
        "https://login.kugou.com",
        "https://wwwapi.kugou.com"
    )
    else -> emptyList()
}

private fun collectProviderCookie(provider: ProviderId): String {
    val cm = CookieManager.getInstance()
    val merged = LinkedHashMap<String, String>()
    providerCookieUrls(provider).forEach { url ->
        val raw = try { cm.getCookie(url) } catch (e: Exception) { null } ?: return@forEach
        raw.split(";").forEach { part ->
            val kv = part.trim()
            if (kv.isEmpty()) return@forEach
            val i = kv.indexOf('=')
            if (i <= 0) return@forEach
            val name = kv.substring(0, i).trim()
            val value = kv.substring(i + 1).trim()
            if (name.isNotEmpty()) merged[name] = value
        }
    }
    return merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
}

private fun isLoggedInCookie(provider: ProviderId, cookie: String): Boolean {
    if (cookie.isBlank()) return false
    val pairs = HashMap<String, String>()
    cookie.split(";").forEach { part ->
        val kv = part.trim()
        val i = kv.indexOf('=')
        if (i > 0) pairs[kv.substring(0, i).trim()] = kv.substring(i + 1).trim()
    }
    return when (provider) {
        ProviderId.NETEASE -> !pairs["MUSIC_U"].isNullOrBlank()
        ProviderId.QQ -> !pairs["qqmusic_key"].isNullOrBlank() ||
            !pairs["qm_keyst"].isNullOrBlank() ||
            !pairs["p_skey"].isNullOrBlank()
        ProviderId.KUGOU -> !pairs["t"].isNullOrBlank() && !pairs["uid"].isNullOrBlank()
        else -> false
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebLoginDialog(
    provider: ProviderId,
    onDismiss: () -> Unit,
    onDone: (String) -> Unit
) {
    val c = LocalIpodColors.current
    val context = LocalContext.current
    val webView = remember(provider.key) {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            settings.userAgentString = WEB_LOGIN_UA
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            cm.setAcceptThirdPartyCookies(this, true)
        }
    }
    var completed by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }

    fun finishLogin(cookie: String) {
        if (completed) return
        completed = true
        try { CookieManager.getInstance().flush() } catch (_: Exception) { }
        onDone(cookie)
    }

    fun manualComplete() {
        if (completed) return
        val cookie = collectProviderCookie(provider)
        if (cookie.isBlank()) {
            Toast.makeText(context, "尚未检测到登录，请先在网页里完成登录", Toast.LENGTH_SHORT).show()
        } else {
            finishLogin(cookie)
        }
    }

    DisposableEffect(webView) {
        onDispose {
            try { webView.stopLoading() } catch (_: Exception) { }
            try { webView.removeAllViews() } catch (_: Exception) { }
            try { webView.destroy() } catch (_: Exception) { }
        }
    }

    Dialog(
        onDismissRequest = {
            if (webView.canGoBack()) webView.goBack() else onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            Modifier.fillMaxSize()
                .background(Brush.verticalGradient(listOf(c.screenTop, c.screenBottom)))
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            Box(
                Modifier.fillMaxWidth().height(56.dp)
                    .background(Brush.verticalGradient(listOf(c.headerTop, c.headerBottom)))
            ) {
                Box(
                    Modifier.align(Alignment.CenterStart).padding(start = 10.dp).size(36.dp)
                        .shadow(3.dp, CircleShape, clip = false)
                        .clip(CircleShape)
                        .background(Brush.verticalGradient(listOf(c.wheelTop, c.wheelBottom)))
                        .border(1.dp, c.wheelEdge, CircleShape)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                            if (webView.canGoBack()) webView.goBack() else onDismiss()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(Modifier.size(9.dp)) {
                        val p = Path().apply {
                            moveTo(size.width * 0.72f, size.height * 0.10f)
                            lineTo(size.width * 0.28f, size.height * 0.50f)
                            lineTo(size.width * 0.72f, size.height * 0.90f)
                        }
                        drawPath(p, c.headerText, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }

                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${provider.label} 登录", color = c.headerText, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text("登录后自动保存 Cookie", color = c.subText, fontSize = 10.sp, maxLines = 1)
                }

                Row(Modifier.align(Alignment.CenterEnd).padding(end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (loading) {
                        CircularProgressIndicator(modifier = Modifier.size(15.dp), color = c.headerText, strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Box(
                        Modifier.height(32.dp).clip(RoundedCornerShape(16.dp))
                            .background(Brush.horizontalGradient(c.selection))
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { manualComplete() }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("完成", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.headerLine))

            Box(
                Modifier.fillMaxWidth().weight(1f).padding(8.dp)
                    .shadow(6.dp, RoundedCornerShape(12.dp), clip = false)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Brush.verticalGradient(listOf(c.screenTop, c.screenBottom)))
                    .border(1.dp, c.deviceBorder.copy(alpha = 0.75f), RoundedCornerShape(12.dp))
            ) {
                AndroidView(
                    factory = { webView },
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp))
                )
            }
        }
    }

    LaunchedEffect(webView) {
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                return !(url.startsWith("http://") || url.startsWith("https://"))
            }
            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                loading = true
            }
            override fun onPageFinished(view: WebView?, url: String?) {
                loading = false
                if (completed) return
                val cookie = collectProviderCookie(provider)
                if (isLoggedInCookie(provider, cookie)) {
                    finishLogin(cookie)
                }
            }
        }
        webView.loadUrl(loginUrlFor(provider))
    }
}

@Composable
private fun rememberCharging(): Boolean {
    val context = LocalContext.current
    var charging by remember { mutableStateOf(isDeviceCharging(context)) }
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                charging = isIntentCharging(intent)
            }
        }
        try {
            context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (e: Exception) {
        }
        onDispose {
            try {
                context.unregisterReceiver(receiver)
            } catch (e: Exception) {
            }
        }
    }
    return charging
}

private fun isDeviceCharging(context: Context): Boolean {
    return try {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        if (bm?.isCharging == true) return true
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        isIntentCharging(intent)
    } catch (e: Exception) {
        false
    }
}

private fun isIntentCharging(intent: Intent?): Boolean {
    if (intent == null) return false
    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
    val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
    return plugged != 0 || status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
}

@Composable
private fun ChargingCable(modifier: Modifier = Modifier, borderColor: Color) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val cx = w / 2f
        val collarW = w * 0.14f
        val collarH = h * 0.12f
        drawRoundRect(
            brush = Brush.verticalGradient(listOf(Color(0xFF3A3A3E), Color(0xFF1E1E21))),
            topLeft = Offset(cx - collarW / 2f, 0f),
            size = Size(collarW, collarH),
            cornerRadius = CornerRadius(collarW * 0.30f, collarW * 0.30f)
        )
        val plugW = w * 0.20f
        val plugTop = collarH * 0.85f
        val plugH = h * 0.34f
        val plugCorner = CornerRadius(plugW * 0.36f, plugW * 0.36f)
        drawRoundRect(
            brush = Brush.verticalGradient(
                listOf(Color(0xFFFBFBFC), Color(0xFFD6D7DB), Color(0xFFA7A8AE)),
                startY = plugTop, endY = plugTop + plugH
            ),
            topLeft = Offset(cx - plugW / 2f, plugTop),
            size = Size(plugW, plugH),
            cornerRadius = plugCorner
        )
        drawRoundRect(
            color = Color.Black.copy(alpha = 0.28f),
            topLeft = Offset(cx - plugW / 2f, plugTop),
            size = Size(plugW, plugH),
            cornerRadius = plugCorner,
            style = Stroke(1.dp.toPx())
        )
        drawLine(
            color = Color.White.copy(alpha = 0.55f),
            start = Offset(cx - plugW * 0.30f, plugTop + plugH * 0.22f),
            end = Offset(cx - plugW * 0.30f, plugTop + plugH * 0.78f),
            strokeWidth = 1.2.dp.toPx(),
            cap = StrokeCap.Round
        )
        val wireTop = plugTop + plugH * 0.92f
        val path = Path().apply {
            moveTo(cx, wireTop)
            lineTo(cx, h * 1.02f)
        }
        val wireW = 5.dp.toPx()
        drawPath(path, Color.Black.copy(alpha = 0.18f), style = Stroke(width = wireW * 1.8f, cap = StrokeCap.Round))
        drawPath(
            path,
            brush = Brush.verticalGradient(
                listOf(Color(0xFFF4F4F5), Color(0xFFD2D3D8), Color(0xFFB4B5BB)),
                startY = wireTop, endY = h
            ),
            style = Stroke(width = wireW, cap = StrokeCap.Round)
        )
        drawPath(
            path,
            color = Color.White.copy(alpha = 0.35f),
            style = Stroke(width = wireW * 0.35f, cap = StrokeCap.Round)
        )
    }
}

@Composable
private fun ImageManagerScreen(vm: IpodViewModel, screen: IpodScreen.ImageManager, app: AppState) {
    val c = LocalIpodColors.current
    val context = LocalContext.current
    val kind = screen.kind
    val title = when (kind) {
        CustomImageStore.COVER -> "歌曲封面图片"
        CustomImageStore.BACKGROUND -> "桌面背景图片"
        CustomImageStore.STICKER -> "不限数量，可贴在屏幕、轮盘或机身任意位置；进入“编辑贴纸”后可拖动、双指缩放和旋转。"
        else -> "图片管理"
    }
    val desc = when (kind) {
        CustomImageStore.COVER -> "歌曲没有封面时从这些图片里随机选一张（同一首歌固定）。"
        CustomImageStore.BACKGROUND -> "放在 iPod 后面作为背景，可添加多张；启动或修改后随机选一张。"
        CustomImageStore.STICKER -> "不限数量，可贴在屏幕、轮盘或机身任意位置；进入“编辑贴纸”后可拖动、双指缩放和旋转。"
        else -> ""
    }
    val files = remember(app.customImageVersion, kind) { CustomImageStore.list(context, kind) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.addCustomImages(kind, uris)
    }
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxWidth().weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Text(desc, color = c.subText, fontSize = 11.sp, lineHeight = 14.sp)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CompactAction("添加图片", true) { picker.launch(arrayOf("image/*")) }
                if (kind == CustomImageStore.STICKER) {
                    CompactAction("编辑贴纸", true) {
                        vm.setStickerEditMode(true)
                        vm.onBack()
                    }
                }
                CompactAction("返回", true) { vm.onBack() }
            }
            Spacer(Modifier.height(8.dp))
            Text("已添加 ${files.size} 张图片", color = c.subText, fontSize = 11.sp)
            Spacer(Modifier.height(2.dp))
            if (files.isEmpty()) {
                Text("还没有添加图片。点“添加图片”可以一次选择多张。", color = c.mutedText, fontSize = 11.sp)
            }
            files.forEachIndexed { index, file ->
                val bmp = remember(file.absolutePath) { decodeLocalImage(file.absolutePath, 360) }
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(46.dp).clip(RoundedCornerShape(4.dp))
                            .background(Brush.verticalGradient(listOf(c.wheelTop, c.wheelBottom))),
                        contentAlignment = Alignment.Center
                    ) {
                        if (bmp != null) {
                            Image(bitmap = bmp, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        } else {
                            Text("图", color = c.mutedText, fontSize = 12.sp)
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("图片 ${index + 1}", color = c.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(file.name, color = c.subText, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                        "删除",
                        color = Color(0xFFE53935),
                        fontSize = 12.sp,
                        modifier = Modifier.clickable { vm.deleteCustomImage(kind, file.absolutePath) }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun LoginGuideDialog(vm: IpodViewModel, app: AppState) {
    val c = LocalIpodColors.current
    Dialog(onDismissRequest = { vm.dismissLoginGuide() }) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Brush.verticalGradient(listOf(c.screenTop, c.screenBottom)))
                .border(1.dp, c.deviceBorder, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("欢迎使用 W's pod", color = c.text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Text(
                "登录网易云 / QQ 音乐 / 酷狗后，可以搜索、播放、收藏以及读取歌单。也可以稍后在“设置 → 对应平台”里登录。",
                color = c.subText, fontSize = 12.sp, lineHeight = 17.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CompactAction("网易云登录", true) { vm.openWebLoginFromGuide(ProviderId.NETEASE.key) }
                CompactAction("QQ 音乐登录", true) { vm.openWebLoginFromGuide(ProviderId.QQ.key) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CompactAction("酷狗登录", true) { vm.openWebLoginFromGuide(ProviderId.KUGOU.key) }
                CompactAction(if (app.guideNeverShow) "不再提示：开" else "不再提示：关", true) {
                    vm.setGuideNeverShow(!app.guideNeverShow)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CompactAction("稍后再说", true) { vm.dismissLoginGuide() }
            }
        }
    }
}

private fun decodeLocalImage(path: String?, maxSide: Int = 1600): ImageBitmap? {
    if (path.isNullOrBlank()) return null
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        var sample = 1
        if (w > 0 && h > 0) {
            while ((w / sample) > maxSide || (h / sample) > maxSide) sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeFile(path, opts)?.asImageBitmap()
    } catch (e: Exception) {
        null
    }
}

private fun performHaptic(view: android.view.View, strong: Boolean) {
    try {
        val ctx = view.context
        val vibrator: android.os.Vibrator? = if (android.os.Build.VERSION.SDK_INT >= 31) {
            val manager = ctx.getSystemService(android.content.Context.VIBRATOR_MANAGER_SERVICE) as? android.os.VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ctx.getSystemService(android.content.Context.VIBRATOR_SERVICE) as? android.os.Vibrator
        }
        if (vibrator != null && vibrator.hasVibrator()) {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                val effect = if (strong) {
                    android.os.VibrationEffect.createOneShot(18L, 160)
                } else {
                    android.os.VibrationEffect.createOneShot(8L, 90)
                }
                vibrator.vibrate(effect)
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(if (strong) 18L else 8L)
            }
            return
        }
    } catch (e: Exception) { }
    try {
        view.performHapticFeedback(
            if (strong) android.view.HapticFeedbackConstants.VIRTUAL_KEY
            else android.view.HapticFeedbackConstants.CLOCK_TICK
        )
    } catch (e: Exception) { }
}

@Composable
private fun LoginInputField(
    value: String,
    placeholder: String,
    keyboardType: KeyboardType,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalIpodColors.current
    BasicTextField(
        value = value,
        onValueChange = { v ->
            val digitsOnly = keyboardType == KeyboardType.Number || keyboardType == KeyboardType.Phone
            val filtered = if (digitsOnly) v.filter { it.isDigit() } else v
            val limit = if (keyboardType == KeyboardType.Number) 6 else if (keyboardType == KeyboardType.Phone) 11 else 60
            onValueChange(filtered.take(limit))
        },
        singleLine = true,
        textStyle = TextStyle(color = c.text, fontSize = 12.sp),
        cursorBrush = SolidColor(c.text),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = modifier.fillMaxWidth().height(34.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(Brush.verticalGradient(listOf(c.wheelTop, c.wheelBottom)))
            .border(1.dp, c.wheelEdge, RoundedCornerShape(7.dp))
            .padding(horizontal = 8.dp, vertical = 8.dp),
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text(placeholder, color = c.mutedText, fontSize = 11.sp)
                inner()
            }
        }
    )
}

@Composable
private fun LoginActionButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    fill: Boolean = false
) {
    val c = LocalIpodColors.current
    Box(
        Modifier.then(if (fill) Modifier.fillMaxWidth() else Modifier)
            .height(31.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (enabled) Brush.horizontalGradient(c.selection)
                else Brush.horizontalGradient(listOf(c.mutedText.copy(alpha = 0.45f), c.mutedText.copy(alpha = 0.45f)))
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { if (enabled) onClick() }
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun PhoneLoginScreen(vm: IpodViewModel, providerKey: String, app: AppState) {
    val c = LocalIpodColors.current
    val provider = ProviderId.values().firstOrNull { it.key == providerKey } ?: ProviderId.NETEASE
    val countdown = app.loginCountdown
    val sending = app.loginSending
    val submitting = app.loginSubmitting
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(c.screenTop, c.screenBottom)))) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 260.dp).verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("手机号登录", color = c.text, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            LoginInputField(
                value = app.loginPhone,
                placeholder = "手机号",
                keyboardType = KeyboardType.Phone,
                onValueChange = vm::updateLoginPhone
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LoginInputField(
                    value = app.loginCode,
                    placeholder = "验证码",
                    keyboardType = KeyboardType.Number,
                    onValueChange = vm::updateLoginCode,
                    modifier = Modifier.weight(1f)
                )
                LoginActionButton(
                    text = when {
                        sending -> "发送中…"
                        countdown > 0 -> "${countdown}s"
                        else -> "获取验证码"
                    },
                    enabled = !sending && countdown <= 0,
                    onClick = { vm.sendLoginCode(providerKey) }
                )
            }
            app.loginError?.let { err ->
                Text(err, color = Color(0xFFE57373), fontSize = 10.sp, lineHeight = 13.sp)
            }
            LoginActionButton(
                text = if (submitting) "登录中…" else "登录",
                enabled = !submitting && app.loginPhone.isNotBlank() && app.loginCode.isNotBlank(),
                onClick = { vm.submitPhoneLogin(providerKey) },
                fill = true
            )
            if (provider == ProviderId.QQ) {
                Text("QQ 音乐请使用官方页面登录（支持手机号、QQ、微信和扫码）。", color = c.subText, fontSize = 10.sp, lineHeight = 13.sp)
            } else if (provider == ProviderId.KUGOU) {
                Text("酷狗支持手机号验证码登录（App 登录态），登录后自动同步个人歌单；如遇人机验证可改用官方页面。", color = c.subText, fontSize = 10.sp, lineHeight = 13.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LoginActionButton(text = "扫码 / 官方登录", enabled = true, onClick = { vm.openEmbeddedLogin(providerKey) })
                LoginActionButton(text = "返回", enabled = true, onClick = { vm.onBack() })
            }
            Text("如果发送验证码需要人机验证，会自动在 iPod 屏幕内打开官方登录页，可直接在那里完成验证码 / 滑块验证并登录。", color = c.mutedText, fontSize = 9.sp, lineHeight = 12.sp)
        }
    }
}

private fun mergeLoginCookies(a: String, b: String): String {
    val map = LinkedHashMap<String, String>()
    fun add(s: String) {
        s.split(";").forEach { part ->
            val kv = part.trim(); val i = kv.indexOf('=')
            if (i > 0) map[kv.substring(0, i).trim()] = kv.substring(i + 1).trim()
        }
    }
    add(a); add(b)
    return map.entries.joinToString("; ") { "${it.key}=${it.value}" }
}

private fun collectAllLoginCookies(provider: ProviderId): String {
    val domains = when (provider) {
        ProviderId.NETEASE -> listOf("https://music.163.com", "https://music.163.com/", "https://interface.music.163.com")
        ProviderId.QQ -> listOf("https://y.qq.com", "https://u.y.qq.com", "https://c.y.qq.com", "https://qq.com", "https://ptlogin2.qq.com")
        ProviderId.KUGOU -> listOf("https://www.kugou.com", "https://m.kugou.com", "https://login-user.kugou.com", "https://passport.kugou.com", "https://wwwapi.kugou.com", "https://login.kugou.com", "https://u.kugou.com", "https://user.kugou.com", "https://kugou.com")
        else -> emptyList()
    }
    return try {
        val cm = CookieManager.getInstance()
        var merged = ""
        for (d in domains) {
            val ck = cm.getCookie(d).orEmpty()
            if (ck.isNotBlank()) merged = mergeLoginCookies(merged, ck)
        }
        merged
    } catch (e: Exception) { "" }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun EmbeddedLoginScreen(vm: IpodViewModel, providerKey: String) {
    val c = LocalIpodColors.current
    val context = LocalContext.current
    val provider = ProviderId.values().firstOrNull { it.key == providerKey } ?: ProviderId.NETEASE
    val webView = remember(provider.key) {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            settings.userAgentString = WEB_LOGIN_UA
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            cm.setAcceptThirdPartyCookies(this, true)
        }
    }
    var completed by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var kgStage by remember { mutableStateOf(0) }
    var kgCookie by remember { mutableStateOf("") }
    var kgFound by remember { mutableStateOf(false) }

    fun kgLog(msg: String) {
        try { android.util.Log.i("WspodKgDom", msg) } catch (_: Exception) { }
    }

    fun finishLogin(cookie: String) {
        if (completed) return
        completed = true
        try { CookieManager.getInstance().flush() } catch (_: Exception) { }
        vm.onWebLoginComplete(provider.key, cookie)
    }

    fun cookieValue(cookie: String, vararg names: String): String {
        for (seg in cookie.split(";")) {
            val kv = seg.trim()
            val i = kv.indexOf('=')
            if (i > 0) {
                val k = kv.substring(0, i).trim()
                if (names.any { it.equals(k, true) }) return kv.substring(i + 1).trim()
            }
        }
        return ""
    }

    fun decodeJsResult(raw: String?): String {
        if (raw.isNullOrBlank() || raw == "null") return ""
        return try {
            val v = JSONTokener(raw).nextValue()
            when (v) {
                is String -> v
                else -> raw
            }
        } catch (e: Exception) { raw }
    }

    fun looksLikeJson(s: String): Boolean {
        val t = s.trim()
        return t.startsWith("{") || t.startsWith("[")
    }

    fun startPageProbe() {
        if (completed) return
        kgStage = 3
        kgLog("load playlist page")
        webView.loadUrl("https://www.kugou.com/yy/html/user/playlist.html")
    }

    fun readXhrResp(i: Int, total: Int) {
        if (completed) return
        if (i >= total) {
            if (kgFound) {
                kgLog("probe success")
                finishLogin(kgCookie)
            } else {
                kgLog("probe no playlist json, load page")
                startPageProbe()
            }
            return
        }
        webView.evaluateJavascript("(function(){try{return window.__wsKgResp[" + i + "]||'';}catch(e){return '';}})()") { v ->
            if (completed) return@evaluateJavascript
            val text = decodeJsResult(v)
            kgLog("xhr[$i] len=${text.length} head=${text.take(300)}")
            if (looksLikeJson(text)) {
                try {
                    val list = KugouProvider.parsePlaylistJson(text)
                    kgLog("xhr[$i] parsed=${list.size}")
                    if (list.isNotEmpty()) {
                        vm.onKugouPlaylistsSynced(text)
                        kgFound = true
                    }
                } catch (e: Exception) {
                    kgLog("xhr[$i] parse fail ${e.message}")
                }
            }
            readXhrResp(i + 1, total)
        }
    }

    fun pollXhr(tries: Int) {
        if (completed) return
        webView.evaluateJavascript("(function(){try{return String(window.__wsKgDone||0);}catch(e){return '0';}})()") { v ->
            val s = decodeJsResult(v).trim()
            if (s == "1") {
                kgLog("xhr done")
                readXhrResp(0, 3)
            } else if (tries < 20) {
                webView.postDelayed({ pollXhr(tries + 1) }, 500L)
            } else {
                kgLog("xhr timeout, read partial")
                readXhrResp(0, 3)
            }
        }
    }

    fun startProbe(cookieIn: String): Boolean {
        if (kgStage != 0) return false
        var token = cookieValue(cookieIn, "t", "token")
        var uid = cookieValue(cookieIn, "uid", "userid")
        if (token.isBlank()) token = vm.kugouStoredToken()
        if (uid.isBlank() && token.isNotBlank()) uid = kgUidFromToken(token)
        if (uid.isBlank()) uid = vm.kugouStoredUid()
        if (token.isBlank() || uid.isBlank()) {
            kgLog("probe skip token=${token.isNotBlank()} uid=${uid.isNotBlank()}")
            return false
        }
        val mid = cookieValue(cookieIn, "kg_mid", "mid")
        val dfid = cookieValue(cookieIn, "kg_dfid", "dfid")
        kgCookie = cookieIn
        kgStage = 1
        val encTok = try { java.net.URLEncoder.encode(token, "UTF-8") } catch (_: Exception) { token }
        val encMid = try { java.net.URLEncoder.encode(mid, "UTF-8") } catch (_: Exception) { mid }
        val encDfid = try { java.net.URLEncoder.encode(dfid, "UTF-8") } catch (_: Exception) { dfid }
        val base = "userid=$uid&token=$encTok&platid=4&page=1&pagesize=100&mid=$encMid&dfid=$encDfid"
        val u1 = "https://www.kugou.com/yy/index.php?r=playlist/user&$base"
        val u2 = "https://www.kugou.com/yy/index.php?r=user/playlist&$base"
        val u3 = "https://www.kugou.com/plist/user?userid=$uid&token=$encTok&page=1&pagesize=100&json=true"
        kgLog("probe xhr start")
        val js = "(function(){try{window.__wsKgDone=0;window.__wsKgResp=[];var urls=['" + u1 + "','" + u2 + "','" + u3 + "'];var i=0;function next(){if(i>=urls.length){window.__wsKgDone=1;return;}var idx=i++;var x=new XMLHttpRequest();x.open('GET',urls[idx],true);x.withCredentials=true;x.onload=function(){window.__wsKgResp[idx]=x.responseText||'';next();};x.onerror=function(){window.__wsKgResp[idx]='ERR';next();};try{x.send();}catch(e){window.__wsKgResp[idx]='ERR:'+e;next();}}next();return 'started';}catch(e){return 'ERR:'+e;}})()"
        webView.evaluateJavascript(js) { v ->
            kgLog("xhr start ret=${decodeJsResult(v).take(120)}")
        }
        pollXhr(0)
        return true
    }

    fun manualComplete() {
        if (completed) return
        try { CookieManager.getInstance().flush() } catch (_: Exception) { }
        val cookie = mergeLoginCookies(collectProviderCookie(provider), collectAllLoginCookies(provider))
        if (provider == ProviderId.KUGOU) {
            if (kgStage != 0) return
            val hasT = cookieValue(cookie, "t", "token").isNotBlank() || vm.kugouStoredToken().isNotBlank()
            if (!hasT) {
                Toast.makeText(context, "尚未检测到登录，请先在页面里完成登录", Toast.LENGTH_SHORT).show()
                return
            }
            val cur = webView.url.orEmpty()
            val onKugouPage = cur.startsWith("https://www.kugou.com/") &&
                !cur.contains("passport") && !cur.contains("login-user") && !cur.contains("login.")
            if (onKugouPage) {
                if (startProbe(cookie)) return
            }
            kgLog("manual: go kugou home for probe")
            webView.loadUrl("https://www.kugou.com/")
            return
        }
        if (cookie.isBlank()) {
            Toast.makeText(context, "尚未检测到登录，请先在页面里完成登录", Toast.LENGTH_SHORT).show()
            return
        }
        finishLogin(cookie)
    }

    DisposableEffect(webView) {
        onDispose {
            try { webView.stopLoading() } catch (_: Exception) { }
            try { webView.removeAllViews() } catch (_: Exception) { }
            try { webView.destroy() } catch (_: Exception) { }
        }
    }

    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(c.screenTop, c.screenBottom)))) {
        Row(
            Modifier.fillMaxWidth().height(38.dp)
                .background(Brush.verticalGradient(listOf(c.headerTop, c.headerBottom)))
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(28.dp).clip(CircleShape)
                    .background(Brush.verticalGradient(listOf(c.wheelTop, c.wheelBottom)))
                    .border(1.dp, c.wheelEdge, CircleShape)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        if (webView.canGoBack() && kgStage == 0) webView.goBack() else vm.onBack()
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("‹", color = c.headerText, fontSize = 18.sp, lineHeight = 18.sp)
            }
            Text(
                "${provider.label} 登录",
                color = c.headerText, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, modifier = Modifier.weight(1f).padding(start = 6.dp)
            )
            if (loading) {
                CircularProgressIndicator(modifier = Modifier.size(13.dp), color = c.headerText, strokeWidth = 2.dp)
                Spacer(Modifier.width(6.dp))
            }
            Box(
                Modifier.height(26.dp).clip(RoundedCornerShape(13.dp))
                    .background(Brush.horizontalGradient(c.selection))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { manualComplete() }
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("完成", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.headerLine))
        Box(Modifier.fillMaxWidth().weight(1f).background(Brush.verticalGradient(listOf(c.screenTop, c.screenBottom)))) {
            AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize())
        }
    }

    LaunchedEffect(webView) {
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                return !(url.startsWith("http://") || url.startsWith("https://"))
            }
            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                loading = true
            }
            override fun onPageFinished(view: WebView?, url: String?) {
                loading = false
                if (completed) return
                val cookie = mergeLoginCookies(collectProviderCookie(provider), collectAllLoginCookies(provider))
                if (provider == ProviderId.KUGOU) {
                    try { android.util.Log.i("WspodKgUid", "pageFinished url=${url}") } catch (_: Exception) { }
                    if (kgStage == 3) {
                        val wv = view ?: return
                        kgStage = 4
                        kgLog("playlist page loaded url=${url}")
                        wv.postDelayed({
                            if (completed) return@postDelayed
                            val js = "(function(){try{var links=[];var as=document.querySelectorAll('a[href]');for(var i=0;i<as.length&&links.length<30;i++){var h=as[i].href||'';if(/playlist|plist|special|collection|diss|gedan/i.test(h)){links.push((as[i].innerText||'').replace(/\\s+/g,' ').slice(0,60)+' | '+h);}}return JSON.stringify({title:document.title||'',text:(document.body?document.body.innerText:'').slice(0,1200),links:links});}catch(e){return JSON.stringify({err:String(e)});}})()"
                            wv.evaluateJavascript(js) { v ->
                                if (completed) return@evaluateJavascript
                                val raw = decodeJsResult(v)
                                kgLog("dom raw len=${raw.length}")
                                try {
                                    val o = JSONObject(raw)
                                    kgLog("dom title=${o.optString("title").take(120)}")
                                    val links = o.optJSONArray("links")
                                    if (links != null) {
                                        for (i in 0 until links.length()) {
                                            kgLog("dom link[$i]=${links.optString(i).take(200)}")
                                        }
                                    }
                                    val tx = o.optString("text")
                                    var start = 0
                                    var seg = 0
                                    while (start < tx.length && seg < 4) {
                                        val end = minOf(tx.length, start + 600)
                                        kgLog("dom text[$seg]=${tx.substring(start, end)}")
                                        start = end
                                        seg++
                                    }
                                } catch (e: Exception) {
                                    kgLog("dom parse fail ${e.message} raw=${raw.take(300)}")
                                }
                                finishLogin(kgCookie.ifBlank { cookie })
                            }
                        }, 2000L)
                        return
                    }
                    if (kgStage != 0) return
                    val t0 = cookieValue(cookie, "t", "token")
                    kgLog("page stage=$kgStage hasT=${t0.isNotBlank()} url=${url}")
                    if (t0.isNotBlank()) {
                        if (startProbe(cookie)) return
                        finishLogin(cookie)
                    }
                    return
                }
                if (isLoggedInCookie(provider, cookie)) finishLogin(cookie)
            }
        }
        webView.loadUrl(loginUrlFor(provider))
    }
}


private fun android.content.Context.findActivity(): android.app.Activity? {
    var ctx: android.content.Context? = this
    while (ctx != null) {
        if (ctx is android.app.Activity) return ctx
        ctx = if (ctx is android.content.ContextWrapper) ctx.baseContext else null
    }
    return null
}
