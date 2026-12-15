package app.pakka

import android.os.Bundle
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import app.pakka.ui.AppViewModel
import app.pakka.ui.Screen
import app.pakka.ui.screens.CameraScreen
import app.pakka.ui.screens.CheckingScreen
import app.pakka.ui.screens.EvalScreen
import app.pakka.ui.screens.AssistedScreen
import app.pakka.ui.screens.ProfileScreen
import app.pakka.ui.screens.SlipsScreen
import app.pakka.core.cheque.DocKind
import app.pakka.ui.screens.GuideAskScreen
import app.pakka.ui.screens.HomeScreen
import app.pakka.ui.screens.ResultScreen
import app.pakka.ui.screens.rememberChequeScanner
import app.pakka.ui.theme.PakkaTheme
import app.pakka.vision.ImageSource

/** FragmentActivity (a ComponentActivity) so BiometricPrompt can attach for the profile unlock. */
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // adb shell am start -n app.pakka/.MainActivity --ez eval true  → opens the evaluation screen
        val openEval = intent?.getBooleanExtra("eval", false) == true
        setContent { PakkaTheme { PakkaApp(openEval = openEval) } }
    }
}

@Composable
private fun PakkaApp(openEval: Boolean, vm: AppViewModel = viewModel()) {
    val context = LocalContext.current
    LaunchedEffect(openEval) { if (openEval) vm.open(Screen.EVAL) }
    // Decided when the image arrives: a scan started from the write-along guide is checked against intent.
    val scan = rememberChequeScanner(
        onImage = { uri -> vm.check(ImageSource.FromUri(uri), fromGuide = vm.screen == Screen.GUIDE_WRITE) },   // keeps vm.docKind
        onError = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() },
    )

    BackHandler(enabled = vm.screen != Screen.HOME) { vm.back() }

    AnimatedContent(vm.screen, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "screen") { s ->
        when (s) {
            Screen.HOME -> HomeScreen(
                onGuide = { vm.startGuide(DocKind.CHEQUE) },
                onScan = { vm.setKind(DocKind.CHEQUE); scan() },
                onCamera = { vm.openCameraCheck(DocKind.CHEQUE) },
                onSample = { vm.check(ImageSource.FromAsset(it.asset, it.label), fromGuide = false, kind = DocKind.CHEQUE) },
                onEval = { vm.open(Screen.EVAL) },
                onSlips = { vm.open(Screen.SLIPS) },
                onAssisted = { vm.open(Screen.ASSISTED) },
            )
            Screen.GUIDE_ASK -> GuideAskScreen(vm)
            Screen.GUIDE_WRITE -> CameraScreen(vm, guideMode = true, onScanner = scan)
            Screen.CAMERA_CHECK -> CameraScreen(vm, guideMode = false, onScanner = scan)
            Screen.CHECKING -> CheckingScreen(vm)
            Screen.RESULT -> ResultScreen(vm, onRescan = scan)
            Screen.EVAL -> EvalScreen(vm)
            Screen.SLIPS -> SlipsScreen(vm, onScan = scan,
                onSample = { s, kind -> vm.check(ImageSource.FromAsset(s.asset, s.label), fromGuide = false, kind = kind) })
            Screen.PROFILE -> ProfileScreen(vm)
            Screen.ASSISTED -> AssistedScreen(vm, onScan = scan)
        }
    }
}
