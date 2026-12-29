@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.mccal.folio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.AssistChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Incremented to focus the All apps search field (e.g. after a middle swipe-down on Home). */
internal val librarySearchFocusRequests = mutableIntStateOf(0)

@Composable
internal fun AppLibrary(
    state: LauncherState,
    query: String,
    onQuery: (String) -> Unit,
    onLaunch: (AppEntry) -> Unit,
    onPin: (String, Boolean) -> Unit,
    onActions: (AppEntry) -> Unit,
    modifier: Modifier = Modifier,
    editing: Boolean = false,
    drag: HomeDragState? = null,
    page: Int? = null,
    onLaunchFrom: (AppEntry, android.graphics.Rect?) -> Unit = { app, _ -> onLaunch(app) },
    onTurnOnWork: (Long) -> Unit = {},
    /** Held by Home so a fold or an unfold, which builds this again for the other layout, keeps the place (LibraryPlace). */
    place: LibraryPlace? = null,
) {
    val ownPlace = remember { LibraryPlace() }
    val kept = place ?: ownPlace
    val appOptionsLabel = stringResource(R.string.app_options)
    val glass = !editing
    val ink = if (glass) Color.White else MaterialTheme.colorScheme.onSurface
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(context) { ModLibrary.load(context) }

    val pinned = remember(state.homeSlots, state.leadingSlots) {
        (state.homeSlots.asSequence() + state.leadingSlots.asSequence()).filterNotNull().toSet()
    }
    val hasWork = state.profiles.any { it.isWork } || state.apps.any { it.kind == ProfileKind.WORK }
    val workSwitch = hasWork && state.libraryWork
    var showWork by kept::work

    val searchFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequest = librarySearchFocusRequests.intValue
    LaunchedEffect(focusRequest) {
        if (focusRequest > 0 && !editing) {
            delay(280)
            runCatching { searchFocus.requestFocus(); keyboard?.show() }
        }
    }

    val listState = rememberLazyListState()
    val selectedProfile = if (showWork) state.profiles.firstOrNull { it.isWork } else state.profiles.firstOrNull { it.isPersonal }
    val listModeOverride = ModLibrary.listModeOverride
    val effectiveCategories = when {
        editing -> false
        listModeOverride != null -> !listModeOverride
        else -> state.libraryCategories
    }
    val browsing = effectiveCategories && !editing && query.isBlank()

    val scrollKey = listOf(showWork, selectedProfile?.available, selectedProfile?.quiet, query, browsing)
    LaunchedEffect(scrollKey) {
        if (kept.scrollKey != scrollKey) listState.requestScrollToItem(0)
        kept.scrollKey = scrollKey
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latestQuery by rememberUpdatedState(query)
    DisposableEffect(lifecycle, editing) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && !editing && latestQuery.isNotEmpty()) onQuery("")
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val visibleApps = remember(state.apps, state.loading, query, showWork, workSwitch, hasWork, state.hiddenApps, editing) {
        val text = query.trim()
        (if (state.loading) emptyList() else state.apps).filter {
            (if (workSwitch) (it.kind == ProfileKind.WORK) == showWork else !(hasWork && it.kind == ProfileKind.WORK)) &&
                appMatches(it, text) && (editing || it.id !in state.hiddenApps)
        }
    }

    var openCategory by kept::category
    val cleared by SuggestionsHistory.generation.collectAsStateWithLifecycle()
    val arranged = ModLibrary.revision.intValue
    val categorized by produceState(emptyMap<LibraryCategory, List<AppEntry>>(), visibleApps, browsing, cleared, arranged) {
        if (!browsing) return@produceState
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val byId = visibleApps.associateBy { it.id }
            val suggestions = RecentApps.load(context).mapNotNull(byId::get).take(8)
            val collator = java.text.Collator.getInstance()
            val grouped = visibleApps.groupBy { LibraryCategory.of(pm, (it.iconFrom ?: it).component.packageName) }
                .mapValues { (_, apps) -> apps.sortedWith(compareBy(collator) { it.label }) }
            ModLibrary.arrange(buildMap {
                if (suggestions.isNotEmpty()) put(LibraryCategory.SUGGESTIONS, suggestions)
                grouped.entries.sortedWith(compareBy({ it.key == LibraryCategory.OTHER }, { -it.value.size })).forEach { put(it.key, it.value) }
            })
        }
    }
    if (!editing) SideEffect { ModLibrary.shown = categorized }

    val groups = remember(visibleApps) {
        visibleApps.groupBy { Pinyin.heading(it.label) }
    }

    val headerPrefixCount = (if (showWork && selectedProfile?.available == false) 1 else 0) +
        (if (!editing && query.isBlank()) 1 else 0) +
        (if (!editing && query.isNotBlank()) 1 else 0)

    val sectionOffsets = remember(groups, headerPrefixCount, browsing) {
        if (browsing || groups.isEmpty()) {
            emptyList()
        } else {
            buildList {
                var idx = headerPrefixCount
                groups.forEach { (letter, entries) ->
                    add(letter to idx)
                    idx += 1 + entries.size
                }
            }
        }
    }

    val listReady = !browsing || categorized.isNotEmpty()
    LaunchedEffect(listReady) {
        if (!listReady) return@LaunchedEffect
        if (kept.index > 0 || kept.offset > 0) listState.scrollToItem(kept.index, kept.offset)
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { (index, offset) -> kept.index = index; kept.offset = offset }
    }

    openCategory?.takeIf { browsing }?.let { category ->
        CategoryFolder(
            title = stringResource(category.title),
            apps = categorized[category].orEmpty(),
            onDismiss = { openCategory = null },
            onLaunch = { openCategory = null; onLaunchFrom(it, null) },
            onLaunchFrom = { app, bounds -> openCategory = null; onLaunchFrom(app, bounds) },
            onActions = { openCategory = null; onActions(it) },
        )
    }

    Surface(
        modifier,
        shape = if (glass) RectangleShape else RoundedCornerShape(FolioRadius.PANEL.dp),
        color = if (glass) Color.Transparent else MaterialTheme.colorScheme.surface,
        contentColor = ink,
        border = null,
    ) {
        Column(
            Modifier.padding(horizontal = FolioSpace.XL.dp)
                .padding(top = if (editing) FolioSpace.LARGE.dp else FolioSpace.SMALL.dp),
        ) {
            if (editing) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.choose_home_apps_title),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        pluralStringResource(R.plurals.pinned, pinned.size, pinned.size),
                        color = ink,
                        fontSize = FolioType.GROUP_LABEL.sp,
                    )
                }
            }
            if (workSwitch) {
                Row(
                    Modifier.fillMaxWidth().padding(top = FolioSpace.COMPACT.dp),
                    horizontalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp),
                ) {
                    IosChip(selected = !showWork, onClick = { showWork = false }, label = { Text(stringResource(R.string.personal)) })
                    IosChip(selected = showWork, onClick = { showWork = true }, label = { Text(stringResource(R.string.work)) })
                }
            }

            if (editing) {
                IosSearchField(
                    query,
                    onQuery,
                    stringResource(R.string.search_apps),
                    Modifier.padding(top = FolioSpace.SMALL.dp, bottom = FolioSpace.XL.dp),
                    fieldModifier = Modifier.testTag("pin-search"),
                    ink = ink,
                    centered = false,
                    pillGlass = false,
                    onSearch = {},
                )
            } else {
                val pillShape = RoundedCornerShape(FolioRadius.LIQUID_PILL.dp)
                val toggleDesc = stringResource(
                    if (effectiveCategories) R.string.drawer_switch_to_az else R.string.drawer_switch_to_categories,
                )
                Row(
                    Modifier.fillMaxWidth().padding(top = FolioSpace.SMALL.dp, bottom = FolioSpace.LARGE.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp),
                ) {
                    Box(
                        Modifier.weight(1f)
                            .clip(pillShape)
                            .liquidGlassShader(cornerDp = FolioRadius.LIQUID_PILL.dp)
                            .border(FolioLiquid.RIM_WIDTH.dp, FolioLiquid.specularRimBrush(), pillShape),
                    ) {
                        IosSearchField(
                            query,
                            onQuery,
                            stringResource(R.string.app_library),
                            Modifier.fillMaxWidth(),
                            fieldModifier = Modifier.focusRequester(searchFocus).testTag("library-search"),
                            ink = ink,
                            centered = glass,
                            pillGlass = glass,
                            onSearch = {
                                if (query.isNotBlank()) openEnterSearch(context, state, query)
                            },
                        )
                    }
                    Row(
                        Modifier
                            .heightIn(min = FolioTouch.MIN.dp)
                            .clip(pillShape)
                            .liquidContainerGlass(pillShape, cornerDp = FolioRadius.LIQUID_PILL.dp)
                            .clickable(role = Role.Button, onClickLabel = toggleDesc) {
                                haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                openCategory = null
                                ModLibrary.setListMode(context, effectiveCategories)
                            }
                            .padding(horizontal = FolioSpace.MEDIUM.dp)
                            .testTag("library-view-toggle"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(FolioSpace.TINY.dp),
                    ) {
                        Icon(
                            if (effectiveCategories) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                            null,
                            tint = ink,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            stringResource(if (effectiveCategories) R.string.drawer_toggle_az else R.string.drawer_toggle_grid),
                            color = ink,
                            fontSize = FolioType.CAPTION.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
            }

            var libraryWidth by remember { mutableStateOf(360.dp) }
            val showScrubber = !editing && !browsing && sectionOffsets.size > 1

            Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    Modifier
                        .fillMaxSize()
                        .edgeFade(listState)
                        .onSizeChanged { libraryWidth = with(density) { it.width.toDp() } }
                        .testTag("all-apps-list"),
                    state = listState,
                    contentPadding = PaddingValues(end = if (showScrubber) 28.dp else 0.dp, bottom = FolioSpace.MEDIUM.dp),
                ) {
                    if (showWork && selectedProfile?.available == false) {
                        item("work-paused") {
                            Column(
                                Modifier.fillMaxWidth().padding(vertical = FolioSpace.XL.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(if (selectedProfile.quiet) stringResource(R.string.work_apps_are_paused) else stringResource(R.string.work_profile_is_unavailable))
                                if (selectedProfile.quiet) {
                                    FolioButton(
                                        stringResource(R.string.turn_on_work_apps),
                                        { onTurnOnWork(selectedProfile.userSerial) },
                                        Modifier.padding(top = FolioSpace.COMPACT.dp),
                                        tag = "turn-on-work",
                                    )
                                }
                            }
                        }
                    }
                    if (!editing && query.isBlank()) {
                        item("downloading") { DownloadingApps(ink) }
                    }
                    if (!editing && query.isNotBlank()) {
                        item("web-search") {
                            WebSearchRow(query, state.searchEngine) { openWebSearch(context, it, query) }
                        }
                    }
                    if (browsing && categorized.isNotEmpty()) {
                        val columns = libraryColumns(libraryWidth.value)
                        items(categorized.entries.toList().chunked(columns), key = { row -> "cat-" + row.first().key.name }) { row ->
                            Row(
                                Modifier.fillMaxWidth().padding(bottom = FolioSpace.COMFY.dp),
                                horizontalArrangement = Arrangement.spacedBy(FolioSpace.COMFY.dp),
                            ) {
                                row.forEach { (cat, apps) ->
                                    CategoryCard(
                                        stringResource(cat.title),
                                        apps,
                                        Modifier.weight(1f),
                                        labelColor = ink,
                                        onLaunch = { onLaunchFrom(it, null) },
                                    ) { openCategory = cat }
                                }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    } else if (groups.isEmpty()) {
                        item {
                            Text(
                                if (state.loading) stringResource(R.string.loading_apps) else stringResource(R.string.no_apps_found),
                                Modifier.padding(vertical = FolioSpace.XL.dp),
                            )
                        }
                    }
                    if (!browsing) {
                        groups.forEach { (letter, entries) ->
                            stickyHeader(key = "heading-$letter") {
                                val badgeShape = RoundedCornerShape(FolioRadius.CONTROL.dp)
                                Row(
                                    Modifier.fillMaxWidth().padding(top = FolioSpace.SMALL.dp, bottom = FolioSpace.SNUG.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        Modifier
                                            .size(width = 32.dp, height = 28.dp)
                                            .then(
                                                if (glass) Modifier.liquidContainerGlass(badgeShape, cornerDp = FolioRadius.CONTROL.dp)
                                                else Modifier.background(MaterialTheme.colorScheme.surfaceContainer, badgeShape),
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(letter, color = ink, fontWeight = FontWeight.SemiBold, fontSize = FolioType.GROUP_LABEL.sp)
                                    }
                                    if (glass) {
                                        HorizontalDivider(
                                            Modifier.weight(1f).padding(start = FolioSpace.COMPACT.dp),
                                            color = FolioColors.LiquidGlassRimTrailing,
                                        )
                                    }
                                }
                            }
                            items(entries, key = { it.id }) { app ->
                                val isPinned = app.id in pinned
                                val launchBounds = remember { android.graphics.Rect() }
                                val iconPlace = remember { arrayOfNulls<LayoutCoordinates>(1) }
                                val dragModifier = if (drag != null) Modifier.dropRegion(drag, DropTarget.Library(app.id), app.id, page) else Modifier
                                val click = {
                                    if (editing) {
                                        onPin(app.id, !isPinned)
                                    } else {
                                        iconPlace[0]?.takeIf { it.isAttached }?.let { launchBounds.set(it.boundsInWindow().toAndroidBounds()) }
                                        onLaunchFrom(app, launchBounds)
                                    }
                                }
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 60.dp)
                                        .then(dragModifier)
                                        .then(if (drag == null) Modifier.liquidTouch(.97f, 0f) else Modifier)
                                        .clip(RoundedCornerShape(FolioRadius.CARD.dp))
                                        .testTag("library-app-${app.id}")
                                        .then(
                                            if (drag == null) Modifier.combinedClickable(onClick = click, onLongClick = { onActions(app) })
                                            else Modifier.clickable(onClick = click).semantics { onLongClick(appOptionsLabel) { onActions(app); true } },
                                        )
                                        .padding(vertical = FolioSpace.SNUG.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    AppIcon(
                                        app,
                                        null,
                                        Modifier.size(40.dp)
                                            .onGloballyPositioned { iconPlace[0] = it }
                                            .clip(RoundedCornerShape(FolioRadius.CONTROL.dp)),
                                    )
                                    Row(Modifier.weight(1f).padding(start = FolioSpace.MEDIUM.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (app.iconFrom == null) NewAppDot(app.packageName, 7.dp)
                                        Column {
                                            Text(app.label, maxLines = 2, fontSize = FolioType.COMPACT.sp)
                                            if (app.kind == ProfileKind.CLONE && app.iconFrom == null) {
                                                Text(
                                                    profileName(app),
                                                    color = ink.copy(alpha = .6f),
                                                    fontSize = FolioType.FOOTNOTE.sp,
                                                    maxLines = 1,
                                                    modifier = Modifier.testTag("library-profile-${app.id}"),
                                                )
                                            }
                                        }
                                    }
                                    if (editing) {
                                        IconButton(onClick = { onPin(app.id, !isPinned) }, Modifier.testTag("pin-${app.id}")) {
                                            Icon(
                                                if (isPinned) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                                if (isPinned) stringResource(R.string.remove_from_home_3, app.label) else stringResource(R.string.pin_to_home, app.label),
                                                tint = if (isPinned) LocalAccent.current.ink else ink.copy(alpha = .35f),
                                                modifier = Modifier.size(24.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (showScrubber) {
                    AlphabetFastScrubber(
                        sections = sectionOffsets,
                        ink = ink,
                        modifier = Modifier.align(Alignment.CenterEnd),
                        onJump = { targetIndex ->
                            scope.launch { listState.scrollToItem(targetIndex) }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AlphabetFastScrubber(
    sections: List<Pair<String, Int>>,
    ink: Color,
    modifier: Modifier = Modifier,
    onJump: (Int) -> Unit,
) {
    val label = stringResource(R.string.drawer_az_scrubber)
    val haptic = LocalHapticFeedback.current
    var activeLetter by remember { mutableStateOf<String?>(null) }
    var activeFraction by remember { mutableStateOf(0f) }
    var railHeight by remember { mutableIntStateOf(1) }
    val latestSections by rememberUpdatedState(sections)
    val pillShape = RoundedCornerShape(FolioRadius.LIQUID_PILL.dp)

    Box(modifier.fillMaxHeight().padding(vertical = FolioSpace.SMALL.dp)) {
        activeLetter?.let { current ->
            val yOffset = ((activeFraction * railHeight) - 64).roundToInt().coerceIn(0, (railHeight - 104).coerceAtLeast(0))
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 34.dp)
                    .offset { IntOffset(0, yOffset) }
                    .size(52.dp)
                    .clip(CircleShape)
                    .liquidContainerGlass(CircleShape, cornerDp = FolioRadius.LIQUID_PILL.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    current,
                    color = FolioColors.LiquidActiveWhite,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .width(24.dp)
                .fillMaxHeight()
                .clip(pillShape)
                .liquidContainerGlass(pillShape, cornerDp = FolioRadius.LIQUID_PILL.dp)
                .onSizeChanged { railHeight = it.height.coerceAtLeast(1) }
                .semantics { contentDescription = label }
                .testTag("library-az-scrubber")
                .pointerInput(sections) {
                    fun updateAt(y: Float) {
                        val list = latestSections
                        if (list.isEmpty() || railHeight <= 0) return
                        val frac = (y / railHeight.toFloat()).coerceIn(0f, 1f)
                        activeFraction = frac
                        val idx = (frac * list.size).toInt().coerceIn(0, list.lastIndex)
                        val (letter, target) = list[idx]
                        if (letter != activeLetter) {
                            activeLetter = letter
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onJump(target)
                        }
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        updateAt(down.position.y)
                        while (true) {
                            val ev = awaitPointerEvent(PointerEventPass.Main)
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) break
                            ch.consume()
                            updateAt(ch.position.y)
                        }
                        activeLetter = null
                    }
                }
                .padding(vertical = FolioSpace.TINY.dp),
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            sections.forEach { (letter, _) ->
                val selected = activeLetter == letter
                Text(
                    letter,
                    color = if (selected) LocalAccent.current.ink else ink.copy(alpha = .78f),
                    fontSize = 10.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    lineHeight = 11.sp,
                )
            }
        }
    }
}

@Composable
private fun WebSearchRow(query: String, engine: String, onSearch: (WebSearchTarget) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = FolioSpace.SMALL.dp)) {
        Text(
            stringResource(R.string.search_1_with, query.trim()),
            fontSize = FolioType.GROUP_LABEL.sp,
            color = Ink.copy(alpha = .75f),
            modifier = Modifier.padding(bottom = FolioSpace.SNUG.dp),
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp),
        ) {
            WebSearchTarget.chips(engine).forEach { target ->
                AssistChip(
                    onClick = { onSearch(target) },
                    label = { Text(target.label) },
                    leadingIcon = {
                        Icon(if (target.ai) Icons.Rounded.AutoAwesome else Icons.Rounded.Public, null, Modifier.size(16.dp))
                    },
                    modifier = Modifier.testTag("web-search-${target.name.lowercase()}"),
                )
            }
        }
    }
}

/** The profile an app is from, as people read it: a clone says Dual, the rest keep the name their profile was given. */
@Composable
internal fun profileName(app: AppEntry): String =
    if (app.kind == ProfileKind.CLONE) stringResource(R.string.profile_dual) else app.profileLabel
