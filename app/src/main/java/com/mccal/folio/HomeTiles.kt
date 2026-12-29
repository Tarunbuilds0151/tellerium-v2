@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.mccal.folio

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import android.appwidget.AppWidgetProviderInfo
import android.os.UserManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextStyle
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@Composable
internal fun DockAppColumn(
    savedDock: List<String?>,
    previewDock: List<String?>,
    appsById: Map<String, AppEntry>,
    rowHeight: Float,
    iconSize: Float,
    drag: HomeDragState,
    target: DropTarget?,
    onLaunch: (AppEntry, android.graphics.Rect?) -> Unit,
    onChoose: (Int) -> Unit,
    magnify: Boolean = false,
    /** How far the icon under the finger swells at its peak (Harborline's Amount), and whether crossing apps ticks. */
    magnifyAmount: Float = .38f,
    magnifyTick: Boolean = true,
    leftHanded: Boolean = false,
    /** Lay the dock out left to right (the bottom bar) instead of top to bottom (the side rail). */
    horizontal: Boolean = false,
) {
    val chooseDockLabel = stringResource(R.string.choose_dock_app)
    val usedRecentlyLabel = stringResource(R.string.used_recently)
    val draggedId = drag.source?.appId
    fun Modifier.slot(index: Int) = (if (horizontal) fillMaxHeight().width(rowHeight.dp) else fillMaxWidth().height(rowHeight.dp))
        .defaultMinSize(minWidth = FolioTouch.MIN.dp, minHeight = FolioTouch.MIN.dp)
        .graphicsLayer {
            val delta = rowHeight.dp.toPx() * index
            if (horizontal) translationX = delta else translationY = delta
        }
    val edit = LocalHomeEdit.current
    val dockTarget = (target as? DropTarget.Dock)?.index
    val source = drag.source?.target as? DropTarget.Dock
    val draggedPreviewIndex = previewDock.indexOf(draggedId)
    val hiddenIndex = when {
        !drag.active || !drag.moved -> null
        dockTarget != null -> draggedPreviewIndex.takeIf { it >= 0 }
        source != null && target !is DropTarget.Home -> draggedPreviewIndex.takeIf { it >= 0 }
        else -> null
    }
    val dimDragged = drag.active && !drag.moved && source != null
    val launchBounds = remember(savedDock.size) { List(savedDock.size) { android.graphics.Rect() } }
    val interactions = remember(savedDock.size) { List(savedDock.size) { MutableInteractionSource() } }
    val reduceMotion = LocalReduceMotion.current
    var launchingSlot by remember { mutableIntStateOf(-1) }
    LaunchedEffect(launchingSlot) { if (launchingSlot >= 0) { delay(PressFeedback.HOLD_MS); launchingSlot = -1 } }
    val density = LocalDensity.current
    val rowHeightPx = with(density) { rowHeight.dp.toPx() }
    val iconShape = remember(iconSize) { RoundedCornerShape((iconSize * .24f).dp) }
    val groupShape = remember { RoundedCornerShape(FolioRadius.GROUP.dp) }
    val cardShape = remember { RoundedCornerShape(FolioRadius.CARD.dp) }
    val touchAxis = remember { mutableStateOf<Float?>(null) }
    val haptic = LocalHapticFeedback.current
    fun along(position: Offset) = if (horizontal) position.x else position.y
    Box((if (horizontal) Modifier.fillMaxHeight().width((rowHeight * savedDock.size).dp) else Modifier.fillMaxWidth().height((rowHeight * savedDock.size).dp))
        .then(if (!magnify) Modifier else Modifier.pointerInput(horizontal, magnifyTick) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            touchAxis.value = along(down.position)
            var lastRow = (along(down.position) / rowHeightPx).toInt()
            while (true) {
                val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                touchAxis.value = along(change.position)
                val row = (along(change.position) / rowHeightPx).toInt()
                if (row != lastRow) { lastRow = row; if (magnifyTick) haptic.perform(FolioHaptic.Scrub) }
            }
            touchAxis.value = null
        }
    })) {
        savedDock.indices.forEach { index ->
            key(index) {
                val cell = DropTarget.Dock(index)
                val savedApp = appsById[savedDock[index]]
                val previewId = previewDock.getOrNull(index)
                val highlighted = drag.active && target == cell
                val gap = hiddenIndex == index
                if (highlighted || gap || previewId == null) {
                    Box(
                        Modifier.slot(index)
                            .then(if (highlighted) Modifier.background(Color.White.copy(alpha = .3f), groupShape) else Modifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            gap -> Box(Modifier.size(iconSize.dp).testTag("drag-gap-dock-$index")
                                .background(Glass.copy(alpha = .16f), cardShape)
                                .border(2.dp, Color.White.copy(alpha = .55f), cardShape))
                            previewId == null -> Icon(Icons.Rounded.Add, null, tint = Color.White, modifier = Modifier.size(24.dp))
                        }
                    }
                }
                val latestDockClick by rememberUpdatedState<() -> Unit>({
                    if (savedApp != null) {
                        if (!edit.active) {
                            if (FolioMotion.v2) launchingSlot = index
                            onLaunch(savedApp, launchBounds[index])
                        }
                    } else {
                        onChoose(index)
                    }
                })
                val openPanel = LocalAppPanel.current
                val quickTapModifier = Modifier.pointerInput(savedApp?.id, index, edit.active) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val slop = viewConfiguration.touchSlop * 1.4f
                        val timeout = viewConfiguration.longPressTimeoutMillis
                        val press = androidx.compose.foundation.interaction.PressInteraction.Press(down.position)
                        interactions[index].tryEmit(press)
                        val startMs = down.uptimeMillis
                        var dragged = false
                        var releasedCleanly = false
                        while (true) {
                            val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Main)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                val elapsed = change.uptimeMillis - startMs
                                val dist = (change.position - down.position).getDistance()
                                if (!dragged && dist <= slop && elapsed < timeout && !change.isConsumed) {
                                    change.consume()
                                    releasedCleanly = true
                                }
                                break
                            }
                            val dist = (change.position - down.position).getDistance()
                            if (dist > slop || (change.uptimeMillis - startMs) >= timeout) {
                                dragged = true
                                break
                            }
                        }
                        if (releasedCleanly) {
                            interactions[index].tryEmit(androidx.compose.foundation.interaction.PressInteraction.Release(press))
                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                            latestDockClick()
                        } else {
                            interactions[index].tryEmit(androidx.compose.foundation.interaction.PressInteraction.Cancel(press))
                        }
                    }
                }
                val dockGestures = rememberIconGestures(
                    savedApp,
                    interactions[index],
                    null,
                    openPanel,
                    null,
                    latestDockClick,
                    plain = Modifier
                        .then(quickTapModifier)
                        .iconSwipes(savedApp?.let { app -> openPanel?.let { { it(app) } } }, null),
                )
                val dockActions = dockGestures.customActions + rememberPanelActions(savedApp, openPanel)
                Box(
                    Modifier.slot(index)
                        .testTag("dock-slot-$index")
                        .dropRegion(drag, cell, savedApp?.id)
                        .semantics(mergeDescendants = true) {
                            contentDescription = savedApp?.label ?: "Choose dock app ${index + 1}"
                            role = Role.Button
                            onClick(label = null) { latestDockClick(); true }
                        }
                        .then(dockGestures.modifier)
                        .semantics {
                            onLongClick(chooseDockLabel) { onChoose(index); true }
                            if (dockActions.isNotEmpty()) customActions = dockActions
                        },
                )
            }
        }

        val ids = remember(savedDock, previewDock) { (savedDock + previewDock).filterNotNull().distinct() }
        ids.forEach { id ->
            val savedIndex = savedDock.indexOf(id)
            val previewIndex = previewDock.indexOf(id)
            val renderIndex = previewIndex.takeIf { it >= 0 } ?: savedIndex.takeIf { it >= 0 } ?: return@forEach
            val app = appsById[id] ?: return@forEach
            key(id) {
                DockAppIconItem(
                    id = id,
                    app = app,
                    savedIndex = savedIndex,
                    renderIndex = renderIndex,
                    visible = previewIndex >= 0 && renderIndex != hiddenIndex,
                    dimDragged = dimDragged && id == draggedId,
                    rowHeight = rowHeight,
                    rowHeightPx = rowHeightPx,
                    iconSize = iconSize,
                    iconShape = iconShape,
                    horizontal = horizontal,
                    leftHanded = leftHanded,
                    reduceMotion = reduceMotion,
                    drag = drag,
                    edit = edit,
                    interaction = interactions[renderIndex],
                    launching = launchingSlot == renderIndex,
                    magnify = magnify,
                    magnifyAmount = magnifyAmount,
                    touchAxis = touchAxis,
                    usedRecentlyLabel = usedRecentlyLabel,
                    launchBounds = launchBounds,
                )
            }
        }
    }
}

@Composable
private fun DockAppIconItem(
    id: String,
    app: AppEntry,
    savedIndex: Int,
    renderIndex: Int,
    visible: Boolean,
    dimDragged: Boolean,
    rowHeight: Float,
    rowHeightPx: Float,
    iconSize: Float,
    iconShape: RoundedCornerShape,
    horizontal: Boolean,
    leftHanded: Boolean,
    reduceMotion: Boolean,
    drag: HomeDragState,
    edit: HomeEditMode,
    interaction: MutableInteractionSource,
    launching: Boolean,
    magnify: Boolean,
    magnifyAmount: Float,
    touchAxis: State<Float?>,
    usedRecentlyLabel: String,
    launchBounds: List<android.graphics.Rect>,
) {
    val pressed by interaction.collectIsPressedAsState()
    val targetOffset = if (horizontal) IntOffset((renderIndex * rowHeightPx).roundToInt(), 0) else IntOffset(0, (renderIndex * rowHeightPx).roundToInt())
    val animatedOffset by animateIntOffsetAsState(
        targetOffset,
        animationSpec = if (drag.active) FolioMotion.spring(FolioMotion.Snap, IntOffset(1, 1)) else androidx.compose.animation.core.snap(),
        label = "dock insertion $id", // english-only
    )
    val slotScale by animateFloatAsState(
        PressFeedback.scale(pressed || launching, false, reduceMotion, PressFeedback.Kind.DOCK, FolioMotion.v2),
        if (reduceMotion) androidx.compose.animation.core.snap() else FolioMotion.spring(PressFeedback.springFor(PressFeedback.Kind.DOCK, FolioMotion.v2)),
        label = "dock press $id", // english-only
    )
    val slotAlpha by animateFloatAsState(
        PressFeedback.alpha(pressed || launching, false, PressFeedback.Kind.DOCK, FolioMotion.v2),
        if (reduceMotion) androidx.compose.animation.core.snap() else FolioMotion.spring(PressFeedback.springFor(PressFeedback.Kind.DOCK, FolioMotion.v2)),
        label = "dock press alpha $id", // english-only
    )
    val opacity by animateFloatAsState(
        if (!visible) 0f else if (dimDragged) .28f else 1f,
        if (drag.active || !visible) FolioMotion.spring(FolioMotion.Quick) else androidx.compose.animation.core.snap(),
        label = "dock insertion visibility $id", // english-only
    )
    val magnification by animateFloatAsState(
        if (!magnify) 1f else touchAxis.value?.let { y ->
            val center = (renderIndex + .5f) * rowHeightPx
            1f + magnifyAmount * (1f - kotlin.math.abs(center - y) / (rowHeightPx * 1.5f)).coerceAtLeast(0f)
        } ?: 1f,
        if (!magnify) androidx.compose.animation.core.snap() else FolioMotion.spring(FolioMotion.Control),
        label = "dock magnify $id", // english-only
    )

    Box(
        Modifier.offset { animatedOffset }
            .then(if (horizontal) Modifier.fillMaxHeight().width(rowHeight.dp) else Modifier.fillMaxWidth().height(rowHeight.dp))
            .graphicsLayer { alpha = opacity * drag.landing.cellAlpha(id) }
            .testTag("dock-app-$id"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(iconSize.dp).testTag("dock-icon-$id")
                .onGloballyPositioned {
                    if (savedIndex >= 0) {
                        launchBounds[savedIndex].set(it.boundsInWindow().toAndroidBounds())
                        IconBounds.update(id, launchBounds[savedIndex])
                    }
                }
                .jiggle(id).foldMotionIcon(),
        ) {
            val removedIcons = LocalRemovedIcons.current
            AppIcon(
                app,
                null,
                Modifier.fillMaxSize().graphicsLayer {
                    val s = slotScale * magnification
                    scaleX = s
                    scaleY = s
                    alpha = slotAlpha * (if (app.available) 1f else UNAVAILABLE_APP_ALPHA)
                    transformOrigin = if (horizontal) androidx.compose.ui.graphics.TransformOrigin(.5f, 1f)
                        else androidx.compose.ui.graphics.TransformOrigin(if (leftHanded) 0f else 1f, .5f)
                },
                shape = iconShape,
            )
            if (edit.active && savedIndex >= 0) {
                JiggleRemoveButton(stringResource(R.string.remove_from_dock, app.label), inset = 6.dp) {
                    removedIcons?.launch(app, launchBounds[savedIndex], iconSize.dp, (iconSize * .24f).dp, false)
                    edit.onRemove(DropTarget.Dock(savedIndex))
                }
            }
        }
        if (!edit.active && app.iconFrom == null && app.packageName in LocalRecentPackages.current) {
            Box(
                Modifier.align(if (horizontal) Alignment.BottomCenter else if (leftHanded) Alignment.CenterEnd else Alignment.CenterStart)
                    .size(5.dp).background(Color.White.copy(alpha = .8f), CircleShape)
                    .semantics { contentDescription = usedRecentlyLabel },
            )
        }
    }
}

internal fun <T> List<T>.slicePage(range: IntRange): List<T> =
    if (isEmpty() || range.first >= size) emptyList() else subList(range.first, minOf(range.last + 1, size))

@Composable
internal fun FolderTile(folder: FolderEntry, apps: Map<String, AppEntry>, size: Float, labels: Boolean,
    drag: HomeDragState, page: Int, modifier: Modifier = Modifier,
    onLaunchApp: ((AppEntry) -> Unit)? = null,
    /** The minus in the corner while icons wiggle; null outside edit mode. */
    onRemove: (() -> Unit)? = null,
    onClick: () -> Unit) {
    val counts0 = LocalBadgeCounts.current
    val unread = remember(folder.appIds, apps, counts0) {
        folder.appIds.mapNotNull { apps[it]?.let(BadgeKey::of) }.distinct().sumOf { counts0[it] ?: 0 }
    }
    val folderApps = pluralStringResource(R.plurals.folder_apps, folder.appIds.size, folder.title, folder.appIds.size)
    val folderLabel = if (unread > 0) pluralStringResource(R.plurals.folder_unread, unread, folderApps, unread) else folderApps
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var opening by remember { mutableStateOf(false) }
    LaunchedEffect(opening) { if (opening) { delay(PressFeedback.HOLD_MS / 2); opening = false } }
    val lifted = LocalOpenMenuId.current == folder.id
    val haptic = LocalHapticFeedback.current
    val editActive = LocalHomeEdit.current.active
    var swipeDistY by remember { mutableFloatStateOf(0f) }
    val swipeModifier = if (onLaunchApp != null && !editActive && !drag.active) {
        Modifier.pointerInput(folder.id) {
            detectVerticalDragGestures(
                onDragStart = { swipeDistY = 0f },
                onDragEnd = {
                    if (swipeDistY < -32f) {
                        val first = folder.appIds.firstOrNull()?.let { apps[it] }
                        if (first != null) {
                            haptic.perform(FolioHaptic.Open)
                            onLaunchApp(first)
                        }
                    }
                    swipeDistY = 0f
                },
                onDragCancel = { swipeDistY = 0f }
            ) { change, dragAmount ->
                if (dragAmount < 0) change.consume()
                swipeDistY += dragAmount
            }
        }
    } else Modifier

    val tileShape = remember(size) { RoundedCornerShape((size * .24f).dp) }
    val miniIconShape = remember { RoundedCornerShape(6.dp) }
    val tapFolder = remember(onClick) { { if (FolioMotion.v2) opening = true; onClick() } }

    Column(modifier.then(swipeModifier).clickable(interactionSource = interaction, indication = null, onClick = tapFolder).dropRegion(drag, DropTarget.Folder(folder.id), page = page, folderId = folder.id)
        .semantics(mergeDescendants = true) {
        contentDescription = folderLabel
    }, horizontalAlignment = Alignment.CenterHorizontally) {
        val tint = LocalFolderColors.current[folder.id]?.let { Color(it) }
        val bounds = remember { android.graphics.Rect() }
        val hovered = drag.moved && drag.source?.appId?.let { !isFolderId(it) } == true &&
            drag.destination(drag.pointer, setOf(page))?.target == DropTarget.Folder(folder.id)
        val lift by animateFloatAsState(if (hovered) 1.12f else 1f, if (drag.moved) FolioMotion.spring(FolioMotion.Quick) else androidx.compose.animation.core.snap(), label = "folder hover")
        Box(Modifier.size(size.dp).graphicsLayer { scaleX = lift; scaleY = lift
                if (FolioMotion.v2) alpha = FolderOpening.tileAlpha(folder.id, FolderOpening.id, FolderOpening.progress) }
            .onGloballyPositioned { bounds.set(it.boundsInWindow().toAndroidBounds()); IconBounds.update(folder.id, bounds) }
            .jiggle(folder.id).foldMotionIcon().pressFeedback(pressed || opening, lifted, size * .24f, kind = PressFeedback.Kind.FOLDER)) {
            val look = LocalIconLook.current
            val counts = LocalBadgeCounts.current
            val dots = LocalBadgeDots.current
            val keys = remember(folder.appIds, apps) { folder.appIds.mapNotNull { apps[it]?.let(BadgeKey::of) }.distinct() }
            val total = if (look.badges == BadgeStyle.OFF) 0 else keys.sumOf { counts[it] ?: 0 }
            val folderBadge = badgeShape(look.badges, keys.any { it in dots && (counts[it] ?: 0) > 0 })
            Box(Modifier.fillMaxSize().clip(tileShape)
                .background(tint?.copy(alpha = .78f) ?: Glass.copy(alpha = .72f)).border(1.dp, Color.White.copy(alpha = .55f), tileShape)
                .testTag("folder-drop-${folder.id}")) {
            folder.appIds.take(4).forEachIndexed { index, id ->
                apps[id]?.let { app ->
                    AppIcon(app, null, Modifier.align(when (index) {
                        0 -> Alignment.TopStart; 1 -> Alignment.TopEnd; 2 -> Alignment.BottomStart; else -> Alignment.BottomEnd
                    }).padding(5.dp).size((size * .38f).dp).clip(miniIconShape))
                }
            }
            }
            val pop = rememberBadgeAppeared(total)
            if (total > 0) IconBadge(total, folderBadge, look.badgeColor.fixed?.let { Color(it) } ?: BadgeRed, look.badgeLook, look.badgeSize.scale, pop = pop)
            val removedIcons = LocalRemovedIcons.current
            if (onRemove != null) JiggleRemoveButton(stringResource(R.string.remove_folder_from_home, folder.title), onRemove = {
                removedIcons?.launchFolder(RemovedFolder(folder.title, tint, folder.appIds.take(4).mapNotNull { apps[it] }), bounds, size.dp, labels)
                onRemove()
            })
        }
        val labelFactor = glanceFontFactor(LocalDensity.current.fontScale)
        if (labels) Text(folder.title, color = LocalHomeInk.current.primary, fontSize = (LocalLabelSize.current.sp * labelFactor).sp,
            lineHeight = (LocalLabelSize.current.lineSp * labelFactor).sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = FolioSpace.TINY.dp),
            style = TextStyle(shadow = LocalHomeInk.current.labelShadow))
    }
}

/** How faint the icon of an app that is turned off or unavailable is drawn, the same .4 as other disabled controls. */
private const val UNAVAILABLE_APP_ALPHA = .4f

@Composable
internal fun AppTile(app: AppEntry, size: Float, labels: Boolean, modifier: Modifier = Modifier, onClick: (android.graphics.Rect) -> Unit, onLongClick: () -> Unit,
    onRemove: (() -> Unit)? = null,
    /** How far a folder plate has grown behind this icon, 0 to 1, while another app is held over its middle (FolderOrRoom). */
    plate: (() -> Float)? = null) {
    val appOptionsLabel = stringResource(R.string.app_options)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var launching by remember { mutableStateOf(false) }
    LaunchedEffect(launching) { if (launching) { delay(PressFeedback.HOLD_MS); launching = false } }
    val lifted = LocalOpenMenuId.current == app.id
    val iconSize = size.dp
    val tileShape = remember(size) { RoundedCornerShape((size * .24f).dp) }
    val bounds = remember { android.graphics.Rect() }
    val removedIcons = LocalRemovedIcons.current
    val removeIcon = onRemove?.let { remove -> { removedIcons?.launch(app, bounds, size.dp, (size * .24f).dp, labels); remove() } }
    val openPanel = LocalAppPanel.current
    val stack = if (app.id in LocalStackedApps.current) LocalIconStack.current else null
    val tap = remember(onRemove, app.id, onClick) { { if (onRemove == null && FolioMotion.v2) launching = true; onClick(bounds) } }
    val gestures = rememberIconGestures(app, interaction, null, openPanel, stack, tap,
        plain = Modifier.iconSwipes(openPanel?.let { { it(app) } }, stack?.let { { it(app) } })
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = tap))
    val a11yActions = gestures.customActions + rememberPanelActions(app, openPanel)
    val badgeLook = LocalIconLook.current
    val badgeKey = BadgeKey.of(app)
    val badgeCount = if (badgeLook.badges == BadgeStyle.OFF || app.iconFrom != null) 0 else LocalBadgeCounts.current[badgeKey] ?: 0
    val badgeKind = badgeShape(badgeLook.badges, badgeKey in LocalBadgeDots.current)
    val spokenLabel = when (badgeSpeech(badgeCount, badgeKind)) {
        BadgeSpeech.COUNT -> pluralStringResource(R.plurals.folder_unread, badgeCount, app.label, badgeCount)
        BadgeSpeech.DOT -> stringResource(R.string.app_has_notifications, app.label)
        BadgeSpeech.NONE -> app.label
    }
    Column(modifier.fillMaxWidth().heightIn(min = 48.dp).semantics(mergeDescendants = true) { contentDescription = spokenLabel }
        .then(gestures.modifier)
        .semantics {
            onLongClick(appOptionsLabel) { onLongClick(); true }
            if (a11yActions.isNotEmpty()) customActions = a11yActions
        }.padding(horizontal = FolioSpace.HAIR.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(iconSize).onGloballyPositioned { bounds.set(it.boundsInWindow().toAndroidBounds()); IconBounds.update(app.id, bounds) }
            .jiggle(app.id).foldMotionIcon()) {
            val still = LocalReduceMotion.current
            if (plate != null) Box(Modifier.matchParentSize().graphicsLayer {
                val p = plate()
                alpha = if (still) p else if (p > .001f) 1f else 0f
                val grown = 1f + FolderOrRoom.PLATE_GROWTH * (if (still) 1f else p); scaleX = grown; scaleY = grown
            }.background(Glass.copy(alpha = .72f), tileShape).border(1.dp, Color.White.copy(alpha = .55f), tileShape))
            if (app.id in LocalStackedApps.current) StackPeek(iconSize)
            AppIcon(app, null, Modifier.fillMaxSize()
                .graphicsLayer {
                    if (plate != null && !still) { val inside = 1f - (1f - FolderOrRoom.ICON_INSIDE) * plate(); scaleX = inside; scaleY = inside }
                    if (!app.available) alpha = UNAVAILABLE_APP_ALPHA
                }
                .pressFeedback(pressed || launching, lifted, size * .24f, kind = PressFeedback.Kind.APP), shape = tileShape)
            if (removeIcon != null) JiggleRemoveButton(stringResource(R.string.remove_from_home_2, app.label), onRemove = removeIcon)
        }
        val ink = LocalHomeInk.current
        if (labels) Row(Modifier.padding(top = FolioSpace.TINY.dp), verticalAlignment = Alignment.CenterVertically) {
            if (app.iconFrom == null) NewAppDot(app.packageName)
            val labelFactor = glanceFontFactor(LocalDensity.current.fontScale)
            Text(app.label, color = ink.primary, fontSize = (LocalLabelSize.current.sp * labelFactor).sp, lineHeight = (LocalLabelSize.current.lineSp * labelFactor).sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, style = TextStyle(shadow = ink.labelShadow))
        }
    }
}
