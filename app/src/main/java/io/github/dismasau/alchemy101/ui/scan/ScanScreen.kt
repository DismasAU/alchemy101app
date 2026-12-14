package io.github.dismasau.alchemy101.ui.scan

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode as MlBarcode
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.dismasau.alchemy101.data.repo.BarcodeLookup
import io.github.dismasau.alchemy101.data.repo.FoodRepository
import io.github.dismasau.alchemy101.domain.Barcode
import io.github.dismasau.alchemy101.domain.MealSlot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface ScanState {
    data object Scanning : ScanState
    data class LookingUp(val barcode: String) : ScanState

    /** The lookup ended without a food to log; [result] says why. */
    data class Stopped(val result: BarcodeLookup) : ScanState
}

@HiltViewModel
class ScanViewModel @Inject constructor(private val foods: FoodRepository) : ViewModel() {
    private val _state = MutableStateFlow<ScanState>(ScanState.Scanning)
    val state: StateFlow<ScanState> = _state

    /**
     * The food to open once a lookup succeeds. It is held as state, not passed to a
     * callback, because a lookup can outlive the screen that started it: rotating or
     * folding the phone rebuilds the screen, and the old one can no longer navigate.
     */
    private val _found = MutableStateFlow<Long?>(null)
    val found: StateFlow<Long?> = _found

    /** Called for every camera frame with a barcode in it; only the first one counts. */
    fun onBarcode(raw: String) {
        if (_state.value != ScanState.Scanning) return
        val barcode = Barcode.normalise(raw) ?: return
        lookUp(barcode)
    }

    fun lookUp(barcode: String) {
        _state.value = ScanState.LookingUp(barcode)
        viewModelScope.launch {
            when (val result = foods.lookupBarcode(barcode)) {
                is BarcodeLookup.Found -> _found.value = result.foodId
                else -> _state.value = ScanState.Stopped(result)
            }
        }
    }

    fun foundHandled() {
        _found.value = null
    }

    fun scanAgain() {
        _state.value = ScanState.Scanning
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanScreen(
    slot: MealSlot,
    onBack: () -> Unit,
    onFound: (Long) -> Unit,
    onAddFromLabel: (barcode: String, name: String?, brand: String?) -> Unit,
    viewModel: ScanViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    var hasCamera by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }
    var refused by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCamera = granted
        refused = !granted
    }
    // The camera permission is asked for here, the first time a scan is started.
    LaunchedEffect(Unit) { if (!hasCamera && !refused) permission.launch(Manifest.permission.CAMERA) }

    // Collected only while the screen is on show, so navigation always has a live screen.
    val found by viewModel.found.collectAsStateWithLifecycle()
    val currentOnFound by rememberUpdatedState(onFound)
    LaunchedEffect(found) {
        found?.let {
            viewModel.foundHandled()
            currentOnFound(it)
        }
    }

    var torch by rememberSaveable { mutableStateOf(false) }
    var typing by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Scan for ${slot.label}") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                when (val current = state) {
                    ScanState.Scanning -> if (hasCamera) {
                        CameraPreview(
                            torch = torch,
                            // Nothing is read behind the type-a-barcode dialog.
                            onBarcode = { if (!typing) viewModel.onBarcode(it) },
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(12.dp)),
                        )
                        // A guide only: a barcode anywhere in view is read.
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.8f)
                                .height(140.dp)
                                .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)),
                        )
                    } else if (refused) {
                        // Shown once the system prompt has been answered with a no.
                        Message(
                            title = "Camera access is off",
                            body = "Scanning needs the camera. You can also type the barcode number instead.",
                        ) {
                            Button(
                                onClick = {
                                    permission.launch(Manifest.permission.CAMERA)
                                },
                                modifier = Modifier.fillMaxWidth().height(56.dp),
                            ) { Text("Allow camera") }
                            // After two refusals Android stops asking, so offer the settings page.
                            OutlinedButton(
                                onClick = {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.fromParts("package", context.packageName, null),
                                        ),
                                    )
                                },
                                modifier = Modifier.fillMaxWidth().height(56.dp),
                            ) { Text("Open app settings") }
                        }
                    }

                    is ScanState.LookingUp -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        CircularProgressIndicator()
                        Text("Looking up ${current.barcode}")
                    }

                    is ScanState.Stopped -> when (val result = current.result) {
                        is BarcodeLookup.NotFound -> Message(
                            title = "Not found",
                            body = "${result.barcode} is not in your foods or on Open Food Facts. " +
                                "Add it from the label once and it will scan straight in next time.",
                        ) {
                            Button(
                                onClick = { onAddFromLabel(result.barcode, null, null) },
                                modifier = Modifier.fillMaxWidth().height(56.dp),
                            ) { Text("Add from label") }
                        }

                        is BarcodeLookup.Incomplete -> Message(
                            title = result.name ?: "Found, but without nutrition",
                            body = "Open Food Facts lists ${result.barcode} without its nutrition panel. " +
                                "Add the numbers from the label once and it will scan straight in next time.",
                        ) {
                            Button(
                                onClick = { onAddFromLabel(result.barcode, result.name, result.brand) },
                                modifier = Modifier.fillMaxWidth().height(56.dp),
                            ) { Text("Add from label") }
                        }

                        is BarcodeLookup.Unreachable -> Message(
                            title = "Could not reach Open Food Facts",
                            body = "${result.barcode} is not in your foods yet, and the online lookup failed. " +
                                "Check your connection and try again, or add it from the label.",
                        ) {
                            Button(
                                onClick = { viewModel.lookUp(result.barcode) },
                                modifier = Modifier.fillMaxWidth().height(56.dp),
                            ) { Text("Try again") }
                            OutlinedButton(
                                onClick = { onAddFromLabel(result.barcode, null, null) },
                                modifier = Modifier.fillMaxWidth().height(56.dp),
                            ) { Text("Add from label") }
                        }

                        is BarcodeLookup.Found -> Unit
                    }
                }
            }

            when (state) {
                ScanState.Scanning -> {
                    if (hasCamera) {
                        FilledTonalButton(
                            onClick = { torch = !torch },
                            modifier = Modifier.fillMaxWidth().height(56.dp),
                        ) { Text(if (torch) "Turn light off" else "Turn light on") }
                    }
                    OutlinedButton(
                        onClick = { typing = true },
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                    ) { Text("Type the barcode") }
                }
                is ScanState.Stopped -> OutlinedButton(
                    onClick = viewModel::scanAgain,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                ) { Text("Scan another") }
                is ScanState.LookingUp -> Unit
            }
        }
    }

    if (typing) {
        TypeBarcodeDialog(
            onDismiss = { typing = false },
            onConfirm = { barcode ->
                typing = false
                viewModel.lookUp(barcode)
            },
        )
    }
}

@Composable
private fun Message(title: String, body: String, actions: @Composable () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        actions()
    }
}

@Composable
private fun TypeBarcodeDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val barcode = Barcode.normalise(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Type the barcode") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { typed -> text = typed.filter { it.isDigit() }.take(13) },
                label = { Text("Number under the bars") },
                singleLine = true,
                isError = text.length >= 8 && barcode == null,
                supportingText = {
                    if (text.length >= 12 && barcode == null) Text("That number has a typo in it.")
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        },
        confirmButton = {
            TextButton(onClick = { barcode?.let(onConfirm) }, enabled = barcode != null) { Text("Look up") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** The back camera, with every frame checked for an EAN or UPC barcode on the phone itself. */
@Composable
private fun CameraPreview(torch: Boolean, onBarcode: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnBarcode by rememberUpdatedState(onBarcode)
    val controller = remember { LifecycleCameraController(context) }

    DisposableEffect(lifecycleOwner) {
        val scanner = BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(
                    MlBarcode.FORMAT_EAN_13,
                    MlBarcode.FORMAT_EAN_8,
                    MlBarcode.FORMAT_UPC_A,
                    MlBarcode.FORMAT_UPC_E,
                )
                .build(),
        )
        val executor = ContextCompat.getMainExecutor(context)
        controller.cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
        controller.setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
        controller.setImageAnalysisAnalyzer(
            executor,
            MlKitAnalyzer(listOf(scanner), ImageAnalysis.COORDINATE_SYSTEM_ORIGINAL, executor) { result ->
                result.getValue(scanner)?.firstNotNullOfOrNull { it.rawValue }?.let { currentOnBarcode(it) }
            },
        )
        controller.bindToLifecycle(lifecycleOwner)
        onDispose {
            controller.clearImageAnalysisAnalyzer()
            controller.unbind()
            scanner.close()
        }
    }
    LaunchedEffect(torch) { controller.enableTorch(torch) }

    AndroidView(
        factory = {
            PreviewView(it).apply {
                // A texture view, unlike the default surface, stays inside rounded corners.
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                this.controller = controller
            }
        },
        modifier = modifier,
    )
}
