package app.rvc.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rvc.ui.components.GlassPanel
import app.rvc.ui.components.LiveBackground
import app.rvc.ui.components.MotionPreferences
import app.rvc.ui.components.reducedMotion
import app.rvc.ui.glass.GlassStyles
import app.rvc.ui.glass.GlassMotion
import app.rvc.ui.screens.AboutScreen
import app.rvc.ui.screens.AddDialog
import app.rvc.ui.screens.AppsScreen
import app.rvc.ui.screens.ConfirmLinkDialog
import app.rvc.ui.screens.HomeScreen
import app.rvc.ui.screens.LocationsScreen
import app.rvc.ui.screens.MessagesScreen
import app.rvc.ui.screens.RoutingDetailScreen
import app.rvc.ui.screens.RoutingScreen
import app.rvc.ui.screens.SettingsScreen
import app.rvc.ui.screens.SubscriptionsScreen
import app.rvc.ui.theme.Rvc
import app.rvc.ui.theme.RvcMotion
import app.rvc.ui.theme.RvcTheme
import app.rvc.ui.theme.RvcType
import app.rvc.vpn.VpnBus
import app.rvc.vpn.VpnState
import kotlinx.coroutines.delay

internal val LocalTvInterface = staticCompositionLocalOf { false }

@Composable
fun RvcRoot(vm: MainViewModel) {
    val television = isTelevision(LocalContext.current)
    CompositionLocalProvider(LocalTvInterface provides television) {
        MotionPreferences { RvcContent(vm, television) }
    }
}

@Composable
private fun RvcContent(vm: MainViewModel, television: Boolean) {
    val context = LocalContext.current
    val settings by vm.store.settings.collectAsStateWithLifecycle()
    val state by VpnBus.state.collectAsStateWithLifecycle()
    RvcTheme(settings.themeMode, settings.accentColor) {
        GlassMotion(enabled = !television && settings.interactiveGlass) {
            if (!television && context is Activity) {
                val dark = Rvc.colors.dark
                SideEffect {
                    val window = context.window
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = !dark
                        isAppearanceLightNavigationBars = !dark
                    }
                }
            }
            val still = reducedMotion()
            BackHandler(enabled = vm.stack.size > 1) { vm.back() }
            LiveBackground(connected = state is VpnState.Connected, style = settings.backgroundStyle) {
                if (television) {
                    TvRoot(vm)
                } else {
                    AnimatedContent(
                        targetState = vm.screen,
                        // Вперёд экран въезжает справа, назад уходит туда же: путь входа и выхода совпадает.
                        // Направление берётся из навигации: transitionSpec может вызываться повторно, считать в нём нельзя.
                        transitionSpec = { screenTransition(vm.navForward, still) },
                        label = "screen",
                    ) { screen ->
                        when (screen) {
                            Screen.Home -> HomeScreen(vm)
                            Screen.Locations -> LocationsScreen(vm)
                            Screen.Subscriptions -> SubscriptionsScreen(vm)
                            Screen.Routing -> RoutingScreen(vm)
                            is Screen.RoutingDetail -> RoutingDetailScreen(vm, screen.id)
                            Screen.Apps -> AppsScreen(vm)
                            Screen.Settings -> SettingsScreen(vm)
                            Screen.Messages -> MessagesScreen(vm)
                            Screen.About -> AboutScreen(vm)
                        }
                    }
                }
                Toasts(vm)
            }
            if (vm.showAdd) AddDialog(vm)
            if (vm.showReceiveTransfer) {
                app.rvc.ui.screens.TvReceiveDialog(vm) { vm.showReceiveTransfer = false }
            }
            val sendOffer = vm.pendingTvPair
            val sendPreselect = vm.sendTransferPreselect
            if (sendOffer != null || sendPreselect != null) {
                app.rvc.ui.screens.TvSendDialog(
                    vm = vm,
                    initialOffer = sendOffer,
                    preselectIds = sendPreselect,
                    onDismiss = {
                        vm.pendingTvPair = null
                        vm.sendTransferPreselect = null
                    },
                )
            }
            vm.pendingLink?.let { ConfirmLinkDialog(it, vm::confirmLink) }
        }
    }
}

private fun screenTransition(forward: Boolean, still: Boolean): ContentTransform {
    if (still) return EnterTransition.None togetherWith ExitTransition.None
    val slide = tween<IntOffset>(320, easing = RvcMotion.Drawer)
    val enterFade = fadeIn(tween(220, easing = RvcMotion.EaseOut))
    val exitFade = fadeOut(tween(160))
    return if (forward) {
        (slideInHorizontally(slide) { it / 3 } + enterFade) togetherWith (slideOutHorizontally(slide) { -it / 6 } + exitFade)
    } else {
        (slideInHorizontally(slide) { -it / 6 } + enterFade) togetherWith (slideOutHorizontally(slide) { it / 3 } + exitFade)
    }
}

/** Всплывающее сообщение снизу: въезжает и уходит по одному пути, держится 2,4 с. */
@Composable
private fun Toasts(vm: MainViewModel) {
    var text by remember { mutableStateOf<String?>(null) }
    var visible by remember { mutableStateOf(false) }
    var stamp by remember { mutableIntStateOf(0) }
    // Обновление подписки отвечает вибрацией: подтверждение или «отказ», как при подключении.
    val hapticView = androidx.compose.ui.platform.LocalView.current
    LaunchedEffect(Unit) {
        vm.haptics.collect { ok ->
            val modern = android.os.Build.VERSION.SDK_INT >= 30
            hapticView.performHapticFeedback(
                when {
                    !modern -> android.view.HapticFeedbackConstants.VIRTUAL_KEY
                    ok -> android.view.HapticFeedbackConstants.CONFIRM
                    else -> android.view.HapticFeedbackConstants.REJECT
                },
            )
        }
    }
    LaunchedEffect(Unit) {
        vm.messages.collect {
            text = it
            visible = true
            stamp++
        }
    }
    LaunchedEffect(stamp) {
        if (visible) {
            delay(2400)
            visible = false
        }
    }
    Box(Modifier.fillMaxSize().navigationBarsPadding().padding(16.dp), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            visible,
            enter = slideInVertically(tween(260, easing = RvcMotion.EaseOut)) { it } + fadeIn(RvcMotion.fast()),
            exit = slideOutVertically(tween(200, easing = RvcMotion.EaseOut)) { it } + fadeOut(RvcMotion.fast()),
        ) {
            GlassPanel(shape = RoundedCornerShape(18.dp), style = GlassStyles.Toast, padding = 14.dp, live = true) {
                Text(text.orEmpty(), style = RvcType.bodyMedium, color = Rvc.colors.text)
            }
        }
    }
}
