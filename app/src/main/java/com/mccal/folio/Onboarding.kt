package com.mccal.folio

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwipeDown
import androidx.compose.material.icons.rounded.SwipeUp
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class OnboardingPage(
    val key: String,
    val title: String,
    val body: String,
    val action: String,
)

/**
 * Streamlined 3-step iOS 27 Liquid Glass onboarding flow:
 * Step 1 ("welcome"): Brand emblem, clean tagline, and Get Started glass pill.
 * Step 2 ("home"): Quick Essentials (optional Default Home App + Standard / Lite Glass Style).
 * Step 3 ("done"): Instant Ready screen leading smoothly onto Home.
 */
@Composable
internal fun Onboarding(
    isDefaultHome: Boolean,
    onMakeDefault: () -> Unit,
    onShadeSetup: () -> Unit,
    systemWallpaper: Boolean,
    onWallpaper: (Boolean) -> Unit,
    onFinish: () -> Unit,
    state: LauncherState? = null,
    model: LauncherModel? = null,
    onOpenBridge: () -> Unit = {},
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("setup_experience", Context.MODE_PRIVATE) }
    val tick = rememberSetupTick().intValue

    LaunchedEffect(context) { ModGlassMode.watch(context) }

    val homeApps = remember(state?.apps, state?.hiddenApps) { state?.let(::onboardingApps) ?: emptyList() }
    val window = LocalConfiguration.current
    val fitRows = remember(window.screenWidthDp, window.screenHeightDp) {
        estimatedHomeRows(window.screenWidthDp.toFloat(), window.screenHeightDp - 48f)
    }

    val pages = remember {
        listOf(
            OnboardingPage(
                key = "welcome",
                title = context.getString(R.string.onboarding_welcome_brand_title),
                body = context.getString(R.string.onboarding_tagline),
                action = context.getString(R.string.get_started),
            ),
            OnboardingPage(
                key = "home",
                title = context.getString(R.string.onboarding_essentials_title),
                body = context.getString(R.string.onboarding_essentials_detail),
                action = context.getString(R.string.continue_button),
            ),
            OnboardingPage(
                key = "done",
                title = context.getString(R.string.onboarding_ready_title),
                body = context.getString(R.string.onboarding_ready_detail),
                action = context.getString(R.string.onboarding_enter_home),
            ),
        )
    }

    var index by rememberSaveable {
        mutableIntStateOf(
            onboardingResumeIndex(
                runCatching { prefs.getString(STEP_KEY, null) }.getOrNull(),
                pages.map { it.key },
            ),
        )
    }

    fun go(to: Int) {
        index = to.coerceIn(0, pages.lastIndex)
        prefs.edit().remove(STEP).putString(STEP_KEY, pages[index].key).apply()
    }

    fun populateStarterAppsIfEmpty() {
        if (state != null && model != null && homeApps.isNotEmpty() && !SetupReplay.active && state.homeSlots.none { it != null }) {
            val starters = initialHomePicks(state, homeApps, firstRun = true, rows = fitRows)
            applyHomePicks(model, homeApps, starters, firstRun = true)
        }
    }

    fun finish() {
        populateStarterAppsIfEmpty()
        prefs.edit().remove(STEP).remove(STEP_KEY).apply()
        FirstUseHints.arm(context)
        onFinish()
    }

    BackHandler(index > 0) { go(index - 1) }

    val page = pages[index]
    val reduceMotion = LocalReduceMotion.current

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("onboarding"),
    ) {
        val compact = maxWidth < FolioLiquid.COMPACT_SCREEN_WIDTH.dp
        val horizontalPad = if (compact) FolioSpace.LARGE.dp else FolioSpace.XXL.dp
        val emblemSize = if (compact) 76.dp else 92.dp
        val iconRadius = RoundedCornerShape(FolioRadius.LIQUID_CARD.dp)

        Column(
            Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 540.dp)
                .fillMaxSize()
                .padding(horizontal = horizontalPad),
        ) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = FolioTouch.MIN.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (index > 0) {
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(FolioRadius.LIQUID_PILL.dp))
                            .clickable(role = Role.Button) { go(index - 1) }
                            .padding(horizontal = FolioSpace.SMALL.dp, vertical = FolioSpace.SMALL.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.ChevronLeft,
                            null,
                            tint = LocalAccent.current.ink,
                            modifier = Modifier.size(24.dp).mirroredForRtl(),
                        )
                        Text(
                            stringResource(R.string.back),
                            color = LocalAccent.current.ink,
                            fontSize = FolioType.BODY.sp,
                        )
                    }
                } else {
                    Text(
                        stringResource(R.string.onboarding_step_progress, index + 1, pages.size),
                        color = Color.White.copy(alpha = .58f),
                        fontSize = FolioType.FOOTNOTE.sp,
                    )
                }
                Spacer(Modifier.weight(1f))
                if (index < pages.lastIndex) {
                    Text(
                        stringResource(R.string.skip),
                        color = LocalAccent.current.ink,
                        fontSize = FolioType.BODY.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(FolioRadius.LIQUID_PILL.dp))
                            .clickable(role = Role.Button) { finish() }
                            .padding(horizontal = FolioSpace.COMPACT.dp, vertical = FolioSpace.SMALL.dp)
                            .testTag("onboarding-skip"),
                    )
                }
            }

            AnimatedContent(
                targetState = index,
                modifier = Modifier.weight(1f),
                label = "onboarding page", // english-only
                transitionSpec = {
                    if (reduceMotion) return@AnimatedContent fadeIn() togetherWith fadeOut()
                    val forward = targetState > initialState
                    (slideInHorizontally { if (forward) it / 4 else -it / 4 } + fadeIn()) togetherWith
                        (slideOutHorizontally { if (forward) -it / 4 else it / 4 } + fadeOut())
                },
            ) { pageIndex ->
                val p = pages[pageIndex]
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(top = if (compact) FolioSpace.LARGE.dp else FolioSpace.XL.dp, bottom = FolioSpace.LARGE.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    when (p.key) {
                        "welcome" -> {
                            val appIcon = remember { folioIconBitmap(context) }
                            Box(
                                Modifier
                                    .size(emblemSize)
                                    .clip(iconRadius)
                                    .liquidContainerGlass(iconRadius, cornerDp = FolioRadius.LIQUID_CARD.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (appIcon != null) {
                                    Image(
                                        appIcon,
                                        null,
                                        Modifier.fillMaxSize().padding(FolioSpace.SMALL.dp).clip(RoundedCornerShape(FolioRadius.PANEL.dp)),
                                    )
                                } else {
                                    Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(40.dp))
                                }
                            }
                        }
                        "home" -> {
                            Box(
                                Modifier
                                    .size(if (compact) 68.dp else 76.dp)
                                    .clip(iconRadius)
                                    .liquidContainerGlass(iconRadius, cornerDp = FolioRadius.LIQUID_CARD.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Tune, null, tint = LocalAccent.current.ink, modifier = Modifier.size(36.dp))
                            }
                        }
                        else -> {
                            Box(
                                Modifier
                                    .size(if (compact) 68.dp else 76.dp)
                                    .clip(iconRadius)
                                    .liquidContainerGlass(iconRadius, cornerDp = FolioRadius.LIQUID_CARD.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.CheckCircle, null, tint = FolioColors.Green, modifier = Modifier.size(38.dp))
                            }
                        }
                    }

                    Text(
                        p.title,
                        color = Color.White,
                        fontSize = cappedSp(if (compact) 28 else 32, HEADLINE_TEXT_CAP),
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        lineHeight = cappedSp(if (compact) 34 else 38, HEADLINE_TEXT_CAP),
                        modifier = Modifier.padding(top = FolioSpace.XL.dp),
                    )
                    Text(
                        p.body,
                        color = Color.White.copy(alpha = .74f),
                        fontSize = FolioType.BODY.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 22.sp,
                        modifier = Modifier.padding(top = FolioSpace.SMALL.dp),
                    )

                    Spacer(Modifier.size(FolioSpace.XL.dp))

                    when (p.key) {
                        "welcome" -> WelcomeGlassCard()
                        "home" -> EssentialsGlassStep(
                            isDefaultHome = isDefaultHome,
                            onMakeDefault = onMakeDefault,
                            tick = tick,
                        )
                        "done" -> ReadyGlassStep()
                    }
                }
            }

            val pillShape = RoundedCornerShape(FolioRadius.LIQUID_PILL.dp)
            val ctaBrush = Brush.verticalGradient(
                listOf(LocalAccent.current.fill, LocalAccent.current.fill.copy(alpha = .86f)),
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .clip(pillShape)
                    .liquidGlassShader(cornerDp = FolioRadius.LIQUID_PILL.dp)
                    .background(ctaBrush, pillShape)
                    .border(FolioLiquid.RIM_WIDTH.dp, FolioLiquid.specularRimBrush(highlighted = true), pillShape)
                    .clickable(role = Role.Button) {
                        if (index < pages.lastIndex) go(index + 1) else finish()
                    }
                    .semantics { contentDescription = page.action }
                    .testTag("onboarding-primary"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    page.action,
                    color = Color.White,
                    fontSize = FolioType.BODY.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = FolioSpace.MEDIUM.dp, bottom = FolioSpace.LARGE.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                pages.indices.forEach { n ->
                    Box(
                        Modifier
                            .padding(horizontal = FolioSpace.TINY.dp)
                            .size(if (n == index) 8.dp else 6.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = if (n == index) 1f else .32f)),
                    )
                }
            }
        }
    }
}

@Composable
private fun WelcomeGlassCard() {
    val cardShape = RoundedCornerShape(FolioRadius.LIQUID_CARD.dp)
    val highlights = listOf(
        Icons.Rounded.AutoAwesome to stringResource(R.string.onboarding_feature_glass),
        Icons.Rounded.Apps to stringResource(R.string.onboarding_feature_library),
        Icons.Rounded.TouchApp to stringResource(R.string.onboarding_feature_motion),
    )
    Column(
        Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .liquidContainerGlass(cardShape, cornerDp = FolioRadius.LIQUID_CARD.dp)
            .padding(vertical = FolioSpace.SMALL.dp),
    ) {
        highlights.forEachIndexed { i, (icon, label) ->
            if (i > 0) MenuDivider()
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = FolioSpace.LARGE.dp, vertical = FolioSpace.MEDIUM.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, tint = LocalAccent.current.ink, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(FolioSpace.MEDIUM.dp))
                Text(label, color = Color.White, fontSize = FolioType.SUBHEAD.sp, lineHeight = 20.sp)
            }
        }
    }
}

@Composable
private fun EssentialsGlassStep(
    isDefaultHome: Boolean,
    onMakeDefault: () -> Unit,
    tick: Int,
) {
    val context = LocalContext.current
    val cardShape = RoundedCornerShape(FolioRadius.LIQUID_CARD.dp)
    val actionPill = RoundedCornerShape(FolioRadius.LIQUID_PILL.dp)
    val liteGlass = ModGlassMode.effectiveLite(context)
    val isHomeActive = remember(isDefaultHome, tick) { isDefaultHome }

    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(FolioSpace.LARGE.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .liquidContainerGlass(cardShape, cornerDp = FolioRadius.LIQUID_CARD.dp)
                .padding(FolioSpace.LARGE.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.Home,
                null,
                tint = if (isHomeActive) FolioColors.Green else LocalAccent.current.ink,
                modifier = Modifier.size(26.dp),
            )
            Column(Modifier.weight(1f).padding(horizontal = FolioSpace.MEDIUM.dp)) {
                Text(
                    stringResource(R.string.onboarding_default_home_card_title),
                    color = Color.White,
                    fontSize = FolioType.BODY.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    stringResource(R.string.onboarding_default_home_card_detail),
                    color = Color.White.copy(alpha = .70f),
                    fontSize = FolioType.FOOTNOTE.sp,
                    lineHeight = 18.sp,
                )
            }
            if (isHomeActive) {
                Row(
                    Modifier
                        .clip(actionPill)
                        .background(FolioColors.Green.copy(alpha = .20f), actionPill)
                        .padding(horizontal = FolioSpace.MEDIUM.dp, vertical = FolioSpace.SMALL.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Check, null, tint = FolioColors.Green, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(FolioSpace.TINY.dp))
                    Text(
                        stringResource(R.string.onboarding_default_home_active),
                        color = FolioColors.Green,
                        fontSize = FolioType.FOOTNOTE.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            } else {
                Text(
                    stringResource(R.string.set),
                    color = Color.White,
                    fontSize = FolioType.SUBHEAD.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(actionPill)
                        .background(LocalAccent.current.fill, actionPill)
                        .clickable(role = Role.Button, onClick = onMakeDefault)
                        .padding(horizontal = FolioSpace.LARGE.dp, vertical = FolioSpace.SMALL.dp)
                        .testTag("onboarding-set-default-home"),
                )
            }
        }

        Column(
            Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .liquidContainerGlass(cardShape, cornerDp = FolioRadius.LIQUID_CARD.dp)
                .padding(vertical = FolioSpace.SMALL.dp),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = FolioSpace.LARGE.dp, vertical = FolioSpace.SMALL.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.BlurOn, null, tint = LocalAccent.current.ink, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(FolioSpace.SMALL.dp))
                Text(
                    stringResource(R.string.onboarding_glass_style_title),
                    color = Color.White.copy(alpha = .78f),
                    fontSize = FolioType.FOOTNOTE.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            MenuDivider()
            GlassStyleOptionRow(
                title = stringResource(R.string.onboarding_glass_standard_title),
                detail = stringResource(R.string.onboarding_glass_standard_detail),
                selected = !liteGlass,
                tag = "onboarding-glass-standard",
                onClick = { ModGlassMode.setLite(context, false) },
            )
            MenuDivider()
            GlassStyleOptionRow(
                title = stringResource(R.string.onboarding_glass_lite_title),
                detail = stringResource(R.string.onboarding_glass_lite_detail),
                selected = liteGlass,
                tag = "onboarding-glass-lite",
                onClick = { ModGlassMode.setLite(context, true) },
            )
        }
    }
}

@Composable
private fun GlassStyleOptionRow(
    title: String,
    detail: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = FolioSpace.LARGE.dp, vertical = FolioSpace.MEDIUM.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = FolioSpace.MEDIUM.dp)) {
            Text(title, color = Color.White, fontSize = FolioType.BODY.sp, fontWeight = FontWeight.SemiBold)
            Text(detail, color = Color.White.copy(alpha = .68f), fontSize = FolioType.FOOTNOTE.sp, lineHeight = 18.sp)
        }
        Icon(
            if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            null,
            tint = if (selected) LocalAccent.current.ink else Color.White.copy(alpha = .42f),
        )
    }
}

@Composable
private fun ReadyGlassStep() {
    val cardShape = RoundedCornerShape(FolioRadius.LIQUID_CARD.dp)
    val tips = listOf(
        Icons.Rounded.SwipeUp to stringResource(R.string.onboarding_ready_tip_drawer),
        Icons.Rounded.SwipeDown to stringResource(R.string.onboarding_ready_tip_shade),
        Icons.Rounded.Settings to stringResource(R.string.onboarding_ready_tip_settings),
    )
    Column(
        Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .liquidContainerGlass(cardShape, cornerDp = FolioRadius.LIQUID_CARD.dp)
            .padding(vertical = FolioSpace.SMALL.dp),
    ) {
        tips.forEachIndexed { i, (icon, tip) ->
            if (i > 0) MenuDivider()
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = FolioSpace.LARGE.dp, vertical = FolioSpace.MEDIUM.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, tint = LocalAccent.current.ink, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(FolioSpace.MEDIUM.dp))
                Text(tip, color = Color.White, fontSize = FolioType.SUBHEAD.sp, lineHeight = 20.sp)
            }
        }
    }
}

private const val STEP = "onboardingStep"
private const val STEP_KEY = "onboardingPage"

/** Preserved onboarding page order for compatibility with saved progress tests. */
internal val ONBOARDING_ORDER = listOf("welcome", "feel", "apps", "nav", "home", "adv", "done")

internal fun onboardingResumeIndex(savedKey: String?, keys: List<String>): Int {
    if (savedKey == null) return 0
    keys.indexOf(savedKey).takeIf { it >= 0 }?.let { return it }
    if (savedKey != "home") return 0
    val after = ONBOARDING_ORDER.indexOf(savedKey)
    return keys.indexOfFirst { ONBOARDING_ORDER.indexOf(it) > after }.takeIf { it >= 0 } ?: keys.lastIndex.coerceAtLeast(0)
}

/** Whether onboarding was launched on first run or replayed from Settings. */
internal object SetupReplay { var active by mutableStateOf(false) }

internal enum class NavChoice { KEEP, BIG, SYSTEM }
