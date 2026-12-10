package com.tknirmal.landeck.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tknirmal.landeck.core.Graph
import com.tknirmal.landeck.core.LinkState
import com.tknirmal.landeck.core.PcLink
import com.tknirmal.landeck.ui.screens.ActionsScreen
import com.tknirmal.landeck.ui.screens.AlertsScreen
import com.tknirmal.landeck.ui.screens.AppsScreen
import com.tknirmal.landeck.ui.screens.ClipboardScreen
import com.tknirmal.landeck.ui.screens.DiscoverScreen
import com.tknirmal.landeck.ui.screens.FilesScreen
import com.tknirmal.landeck.ui.screens.HomeScreen
import com.tknirmal.landeck.ui.screens.MediaScreen
import com.tknirmal.landeck.ui.screens.MoreScreen
import com.tknirmal.landeck.ui.screens.PairScreen
import com.tknirmal.landeck.ui.screens.PlayerScreen
import com.tknirmal.landeck.ui.screens.PowerScreen
import com.tknirmal.landeck.ui.screens.ProcessesScreen
import com.tknirmal.landeck.ui.screens.RemoteScreen
import com.tknirmal.landeck.ui.screens.ScreenViewScreen
import com.tknirmal.landeck.ui.screens.SettingsScreen
import com.tknirmal.landeck.ui.screens.TerminalScreen

enum class Tab(val icon: String, val label: String) {
    Home("home", "Home"), Remote("mouse", "Remote"), Media("music", "Media"), Files("folder", "Files"), More("grid", "More")
}

sealed class Route(val tab: Tab?) {
    data object Discover : Route(null)
    data class Pair(val ip: String, val port: Int, val name: String, val id: String?) : Route(null)
    data object Home : Route(Tab.Home)
    data object Remote : Route(Tab.Remote)
    data object Media : Route(Tab.Media)
    data class Files(val root: String? = null, val path: String = "", val title: String = "Files") : Route(Tab.Files)
    data object More : Route(Tab.More)
    data class Player(val root: String, val path: String, val name: String) : Route(null)
    data object Power : Route(Tab.More)
    data object Apps : Route(Tab.More)
    data object Processes : Route(Tab.More)
    data object Clipboard : Route(Tab.More)
    data object Screen : Route(Tab.More)
    data object Actions : Route(Tab.More)
    data object Terminal : Route(Tab.More)
    data object Alerts : Route(Tab.More)
    data object Settings : Route(Tab.More)
}

class Nav(start: Route) {
    var stack by mutableStateOf(listOf(start))
        private set
    var forward by mutableStateOf(true)
        private set

    val top: Route get() = stack.last()

    fun go(r: Route) { forward = true; stack = stack + r }
    fun back(): Boolean {
        if (stack.size <= 1) return false
        forward = false; stack = stack.dropLast(1); return true
    }
    fun reset(r: Route) { forward = true; stack = listOf(r) }
    fun tab(t: Tab) {
        val root = when (t) {
            Tab.Home -> Route.Home; Tab.Remote -> Route.Remote; Tab.Media -> Route.Media
            Tab.Files -> Route.Files(); Tab.More -> Route.More
        }
        if (stack.size == 1 && stack[0] == root) return
        forward = true
        stack = listOf(root)
    }
}

/** What every screen gets handed. */
class Ui(val graph: Graph, val nav: Nav, val link: PcLink?, val toaster: Toaster)

@Composable
fun LanDeckRoot(graph: Graph, open: String?) {
    LanDeckTheme {
        val toaster = remember { Toaster() }
        ProvideToaster(toaster) {
            val pcs by graph.prefs.pcs.collectAsState()
            val link by graph.link.collectAsState()
            val nav = remember { Nav(if (pcs.isEmpty()) Route.Discover else routeFor(open)) }
            LaunchedEffect(pcs.isEmpty()) {
                if (pcs.isEmpty() && nav.top !is Route.Discover && nav.top !is Route.Pair) nav.reset(Route.Discover)
            }
            BackHandler(enabled = nav.stack.size > 1) { nav.back() }
            BackHandler(enabled = nav.stack.size == 1 && nav.top != Route.Home && nav.top.tab != null) { nav.tab(Tab.Home) }
            val ui = Ui(graph, nav, link, toaster)
            Box(Modifier.fillMaxSize().background(Ld.Ground)) {
                val top = nav.top
                AnimatedContent(
                    targetState = top,
                    transitionSpec = { transition(initialState, targetState, nav.forward) },
                    label = "nav",
                    contentKey = { it },
                ) { r -> Content(r, ui) }
                val showBar = top.tab != null
                AnimatedVisibility(
                    showBar, Modifier.align(Alignment.BottomCenter),
                    enter = slideInVertically(Motion.slide) { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut(),
                ) { BottomBar(top.tab ?: Tab.Home) { nav.tab(it) } }
                ToastHost(toaster, Modifier.align(Alignment.TopCenter))
            }
        }
    }
}

/** Where a notification (or a launcher shortcut) asked the app to open. */
private fun routeFor(open: String?): Route = when (open) {
    "alerts" -> Route.Alerts; "power" -> Route.Power; "apps" -> Route.Apps; "processes" -> Route.Processes
    "clipboard" -> Route.Clipboard; "actions" -> Route.Actions; "terminal" -> Route.Terminal
    "settings" -> Route.Settings; "remote" -> Route.Remote; "media" -> Route.Media; "files" -> Route.Files()
    "screen" -> Route.Screen; "more" -> Route.More
    else -> Route.Home
}

private fun transition(from: Route, to: Route, forward: Boolean): ContentTransform {
    val tabSwitch = from.tab != null && to.tab != null && from.tab != to.tab &&
        (to == Route.Home || to == Route.Remote || to == Route.Media || to is Route.Files && to.root == null || to == Route.More)
    return when {
        tabSwitch -> (fadeIn(tween(220, delayMillis = 60)) + scaleIn(initialScale = 0.985f, animationSpec = tween(260, delayMillis = 60)))
            .togetherWith(fadeOut(tween(110)))
        forward -> (slideInHorizontally(Motion.slide) { it / 5 } + fadeIn(tween(220)))
            .togetherWith(slideOutHorizontally(Motion.slide) { -it / 10 } + fadeOut(tween(160)))
        else -> (slideInHorizontally(Motion.slide) { -it / 10 } + fadeIn(tween(220)))
            .togetherWith(slideOutHorizontally(Motion.slide) { it / 5 } + fadeOut(tween(160)))
    }
}

@Composable
private fun Content(r: Route, ui: Ui) {
    when (r) {
        Route.Discover -> DiscoverScreen(ui)
        is Route.Pair -> PairScreen(ui, r)
        Route.Home -> HomeScreen(ui)
        Route.Remote -> RemoteScreen(ui)
        Route.Media -> MediaScreen(ui)
        is Route.Files -> FilesScreen(ui, r)
        Route.More -> MoreScreen(ui)
        is Route.Player -> PlayerScreen(ui, r)
        Route.Power -> PowerScreen(ui)
        Route.Apps -> AppsScreen(ui)
        Route.Processes -> ProcessesScreen(ui)
        Route.Clipboard -> ClipboardScreen(ui)
        Route.Screen -> ScreenViewScreen(ui)
        Route.Actions -> ActionsScreen(ui)
        Route.Terminal -> TerminalScreen(ui)
        Route.Alerts -> AlertsScreen(ui)
        Route.Settings -> SettingsScreen(ui)
    }
}

// --------------------------------------------------------------------------------------------
// bottom bar: icons and short labels on the page's own ground; the active one brightens and
// gets a small lit dot. Nothing else competes with the content.

val BarHeight = 64.dp

@Composable
private fun BottomBar(active: Tab, onTab: (Tab) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Ld.Ground)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Ld.Line))
        BoxWithConstraints(Modifier.readable(560.dp).height(BarHeight)) {
            val w = maxWidth / Tab.entries.size
            val x by animateDpAsState(w * active.ordinal + w / 2 - 2.dp, Motion.bouncy(), label = "dot")
            Row(Modifier.fillMaxSize()) {
                Tab.entries.forEach { t ->
                    val on = t == active
                    val c by animateColorAsState(if (on) Ld.Ink else Ld.Ink3, label = "tab")
                    Column(
                        Modifier.weight(1f).height(BarHeight).pressable(scale = 0.9f) { onTab(t) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Glyph(t.icon, tint = c, size = 22.dp)
                        Spacer(Modifier.height(4.dp))
                        Text(t.label, style = Type.Meta.copy(color = c, fontSize = Type.Meta.fontSize))
                    }
                }
            }
            Box(Modifier.offset(x = x, y = 6.dp).size(4.dp).clip(CircleShape).background(Ld.Accent))
        }
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

// --------------------------------------------------------------------------------------------
// screen scaffold

@Composable
fun ScreenList(
    ui: Ui,
    title: String?,
    modifier: Modifier = Modifier,
    back: Boolean = ui.nav.stack.size > 1,
    state: LazyListState = rememberLazyListState(),
    actions: @Composable () -> Unit = {},
    banner: Boolean = true,
    bottomGap: Dp = if (ui.nav.top.tab != null) BarHeight + 24.dp else 24.dp,
    content: LazyListScope.() -> Unit,
) {
    LazyColumn(
        modifier.fillMaxSize().readable(),
        state = state,
        contentPadding = PaddingValues(start = Dims.Pad, end = Dims.Pad, bottom = bottomGap),
    ) {
        item(key = "__header") {
            Column(Modifier.statusBarsPadding()) {
                if (title != null || back) Header(ui, title, back, actions)
                if (banner) LinkBanner(ui.link)
            }
        }
        content()
        item(key = "__nav") { Spacer(Modifier.navigationBarsPadding()) }
    }
}

@Composable
fun Header(ui: Ui, title: String?, back: Boolean, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        if (back) {
            RoundIcon("chevron-left", size = 42.dp, bg = Ld.Surface) { ui.nav.back() }
            Spacer(Modifier.width(12.dp))
        }
        if (title != null) {
            Text(title, style = Type.Title, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { actions() }
    }
}

/** Shown under a header whenever the PC isn't reachable; says what's happening, not just "error". */
@Composable
fun LinkBanner(link: PcLink?) {
    link ?: return
    val state by link.state.collectAsState()
    val visible = state !is LinkState.Online && state != LinkState.Idle
    AnimatedVisibility(visible, enter = fadeIn() + androidx.compose.animation.expandVertically(), exit = fadeOut() + androidx.compose.animation.shrinkVertically()) {
        val (text, tone) = when (val s = state) {
            is LinkState.Searching -> (if (s.attempt == 0) "Connecting to ${link.pc.name}…" else "Looking for ${link.pc.name} on this network…") to Ld.Ink2
            is LinkState.Waiting -> "${link.pc.name} isn't answering. Is it on and on this Wi-Fi? Retrying by itself." to Ld.Warn
            LinkState.Revoked -> "This phone was removed on the PC. Pair again to continue." to Ld.Danger
            else -> "" to Ld.Ink2
        }
        Row(
            Modifier.fillMaxWidth().padding(bottom = 14.dp).clip(RoundedCornerShape(16.dp)).background(Ld.Surface)
                .pressable(scale = 0.99f) { link.kick() }.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state is LinkState.Searching) Spinner(size = 16.dp, color = Ld.Ink2) else PulseDot(tone, state is LinkState.Waiting)
            Spacer(Modifier.width(12.dp))
            Text(text, style = Type.Label.copy(color = tone), modifier = Modifier.weight(1f))
        }
    }
}

/** Runs [block] against the API with a toast on failure. Returns null when it failed. */
suspend fun <T> Ui.call(okText: String? = null, block: suspend (com.tknirmal.landeck.core.Api) -> T): T? {
    val l = link ?: run { toaster.error("No PC paired yet."); return null }
    return try {
        block(l.api).also { if (okText != null) toaster.show(okText) }
    } catch (e: com.tknirmal.landeck.core.ApiException) {
        toaster.error(e.message ?: "Something went wrong.")
        null
    } catch (e: Exception) {
        toaster.error("Something went wrong on the phone.")
        null
    }
}
