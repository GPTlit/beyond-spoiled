package com.example.ui.remote

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.remote.BeyondRemoteCoordinator
import com.example.remote.DiscoveredTvEndpoint
import com.example.remote.QrCodeCodec
import com.example.remote.RemoteConnectionState
import com.example.remote.RemoteQrPayload
import com.example.remote.SavedTvDevice
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * Mandatory first screen when opening TV Remote on phone:
 * Opens directly into full-screen CameraX QR scanner before any device list or remote screen.
 */
@Composable
fun RemoteQrScannerScreen(
    currentUser: FirebaseUser?,
    onConnectedToRemote: () -> Unit,
    onSignInOnPhoneFirst: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionRequestedOnce by remember { mutableStateOf(false) }
    var torchEnabled by remember { mutableStateOf(false) }
    var showFallbackSheet by remember { mutableStateOf(false) }
    var scannerErrorBanner by remember { mutableStateOf<String?>(null) }
    var cameraAvailable by remember { mutableStateOf(true) }
    var cameraRestartNonce by remember { mutableIntStateOf(0) }

    var pendingAuthRequest by remember { mutableStateOf<RemoteQrPayload.AuthSignInRequest?>(null) }
    var isAuthApprovalBusy by remember { mutableStateOf(false) }
    var authApprovalError by remember { mutableStateOf<String?>(null) }

    val connectionState by BeyondRemoteCoordinator.connectionStateFlow(context).collectAsState()
    val discoveredTvs by BeyondRemoteCoordinator.discoveredTvsFlow(context).collectAsState()
    val isDiscovering by BeyondRemoteCoordinator.isDiscoveringFlow(context).collectAsState()
    val savedTvs by BeyondRemoteCoordinator.savedTvs.collectAsState()

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        permissionRequestedOnce = true
        if (!granted) {
            scannerErrorBanner = null
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission && !permissionRequestedOnce) {
            permissionRequestedOnce = true
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
        BeyondRemoteCoordinator.startPhoneDiscovery(context)
    }

    DisposableEffect(Unit) {
        onDispose {
            BeyondRemoteCoordinator.stopPhoneDiscovery()
        }
    }

    // Automatic transition straight to the Remote interface upon valid pairing connection
    LaunchedEffect(connectionState) {
        when (val st = connectionState) {
            is RemoteConnectionState.Connected -> {
                scannerErrorBanner = null
                onConnectedToRemote()
            }
            is RemoteConnectionState.Error -> {
                scannerErrorBanner = st.message
            }
            else -> Unit
        }
    }

    fun handleScannedQrString(rawText: String) {
        if (pendingAuthRequest != null) return
        when (val parsed = RemoteQrPayload.parse(rawText)) {
            is RemoteQrPayload.PairInvite -> {
                scannerErrorBanner = null
                showFallbackSheet = false
                BeyondRemoteCoordinator.connectWithPairInvite(context, parsed)
            }
            is RemoteQrPayload.AuthSignInRequest -> {
                scannerErrorBanner = null
                showFallbackSheet = false
                authApprovalError = null
                pendingAuthRequest = parsed
            }
            is RemoteQrPayload.Expired -> {
                scannerErrorBanner = "This ${parsed.kind} QR code has expired. Refresh the QR code on TV and scan again."
            }
            is RemoteQrPayload.Invalid -> {
                scannerErrorBanner = parsed.reason
            }
        }
    }

    BackHandler {
        when {
            pendingAuthRequest != null -> pendingAuthRequest = null
            showFallbackSheet -> showFallbackSheet = false
            else -> onClose()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("remote_qr_scanner_screen")
    ) {
        if (hasCameraPermission && cameraAvailable && !showFallbackSheet) {
            val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
            val lastDecodeMs = remember { AtomicLong(0L) }
            val lastPayloadRef = remember { mutableStateOf<String?>(null) }
            var boundCamera by remember { mutableStateOf<androidx.camera.core.Camera?>(null) }

            LaunchedEffect(torchEnabled, boundCamera) {
                runCatching { boundCamera?.cameraControl?.enableTorch(torchEnabled) }
            }

            DisposableEffect(Unit) {
                onDispose {
                    analyzerExecutor.shutdownNow()
                }
            }

            AndroidView(
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                    }
                },
                update = { previewView ->
                    val providerFuture = ProcessCameraProvider.getInstance(context)
                    providerFuture.addListener({
                        runCatching {
                            val cameraProvider = providerFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }
                            val analysis = ImageAnalysis.Builder()
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build()
                                .also { imageAnalysis ->
                                    imageAnalysis.setAnalyzer(analyzerExecutor) { imageProxy ->
                                        try {
                                            val now = System.currentTimeMillis()
                                            if (now - lastDecodeMs.get() >= 180L) {
                                                lastDecodeMs.set(now)
                                                val yPlane = imageProxy.planes.firstOrNull()
                                                if (yPlane != null) {
                                                    val buffer = yPlane.buffer
                                                    val rowStride = yPlane.rowStride
                                                    val w = imageProxy.width
                                                    val h = imageProxy.height
                                                    val yBytes = ByteArray(w * h)
                                                    if (rowStride == w) {
                                                        buffer.get(yBytes, 0, minOf(buffer.remaining(), yBytes.size))
                                                    } else {
                                                        val rowBuf = ByteArray(rowStride)
                                                        for (r in 0 until h) {
                                                            val toRead = minOf(rowStride, buffer.remaining())
                                                            if (toRead < w) break
                                                            buffer.get(rowBuf, 0, toRead)
                                                            System.arraycopy(rowBuf, 0, yBytes, r * w, w)
                                                        }
                                                    }
                                                    val decoded = QrCodeCodec.decodeQrFromYuvPlane(yBytes, w, h)
                                                    if (!decoded.isNullOrBlank() && decoded != lastPayloadRef.value) {
                                                        lastPayloadRef.value = decoded
                                                        ContextCompat.getMainExecutor(context).execute {
                                                            handleScannedQrString(decoded)
                                                        }
                                                    }
                                                }
                                            }
                                        } finally {
                                            imageProxy.close()
                                        }
                                    }
                                }

                            cameraProvider.unbindAll()
                            boundCamera = cameraProvider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                analysis
                            )
                            runCatching { boundCamera?.cameraControl?.enableTorch(torchEnabled) }
                        }.onFailure {
                            cameraAvailable = false
                        }
                    }, ContextCompat.getMainExecutor(context))
                },
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("remote_qr_camera_preview_$cameraRestartNonce")
            )

            // Minimalist viewfinder cutout + corners
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            ) {
                drawRect(color = Color(0x99000000))
                val boxSize = minOf(size.width, size.height) * 0.68f
                val left = (size.width - boxSize) / 2f
                val top = (size.height - boxSize) / 2f - size.height * 0.04f
                drawRoundRect(
                    color = Color.Transparent,
                    topLeft = Offset(left, top),
                    size = Size(boxSize, boxSize),
                    cornerRadius = CornerRadius(28f, 28f),
                    blendMode = BlendMode.Clear
                )
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(left, top),
                    size = Size(boxSize, boxSize),
                    cornerRadius = CornerRadius(28f, 28f),
                    style = Stroke(width = 4f)
                )
            }
        } else if (!showFallbackSheet) {
            // Permission denied or no camera available -> Retry Camera + Manual Connect alternatives
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF141414))
                        .border(1.dp, Color(0xFF333333), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.CameraAlt,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = if (!hasCameraPermission) {
                        stringResource(R.string.tv_remote_camera_denied_title)
                    } else {
                        "Camera Preview Unavailable"
                    },
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = stringResource(R.string.tv_remote_camera_denied_body),
                    color = Color(0xFFA8A8A8),
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp
                )

                Spacer(modifier = Modifier.height(22.dp))

                Button(
                    onClick = {
                        cameraAvailable = true
                        cameraRestartNonce += 1
                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("remote_retry_camera_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.tv_remote_retry_camera),
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedButton(
                    onClick = { showFallbackSheet = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    border = BorderStroke(1.dp, Color(0xFF3D3D3D)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("remote_manual_connect_button")
                ) {
                    Icon(Icons.Default.Wifi, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.tv_remote_manual_pair),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Top Bar overlay on Camera
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .background(Color(0xAA111111))
                    .border(1.dp, Color(0x44FFFFFF), CircleShape)
                    .testTag("remote_scanner_close_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close TV Remote Scanner",
                    tint = Color.White
                )
            }

            if (hasCameraPermission && cameraAvailable && !showFallbackSheet) {
                IconButton(
                    onClick = { torchEnabled = !torchEnabled },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(if (torchEnabled) Color.White else Color(0xAA111111))
                        .border(1.dp, Color(0x44FFFFFF), CircleShape)
                        .testTag("remote_scanner_torch_button")
                ) {
                    Icon(
                        imageVector = if (torchEnabled) Icons.Default.FlashlightOn else Icons.Default.FlashlightOff,
                        contentDescription = if (torchEnabled) "Turn off torch" else "Turn on torch",
                        tint = if (torchEnabled) Color.Black else Color.White
                    )
                }
            }
        }

        // Bottom Instructions + Connecting Status + Subtle Manual / Discovered fallback button (camera active only)
        if (hasCameraPermission && cameraAvailable && !showFallbackSheet && pendingAuthRequest == null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when (val st = connectionState) {
                    is RemoteConnectionState.Connecting,
                    is RemoteConnectionState.Reconnecting -> {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White)
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color.Black
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.tv_remote_connecting),
                                color = Color.Black,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                    else -> Unit
                }

                val errMsg = scannerErrorBanner
                if (!errMsg.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xEE181818))
                            .border(1.dp, Color(0xFF424242), RoundedCornerShape(12.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = errMsg,
                            color = Color.White,
                            fontSize = 12.5.sp,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { scannerErrorBanner = null }) {
                            Text("Retry", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                }

                Text(
                    text = stringResource(R.string.tv_remote_scan_title),
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.tv_remote_scan_subtitle),
                    color = Color(0xFFC4C4C4),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(14.dp))

                OutlinedButton(
                    onClick = { showFallbackSheet = true },
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color(0x99121212),
                        contentColor = Color.White
                    ),
                    border = BorderStroke(1.dp, Color(0x66FFFFFF)),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("remote_manual_connect_button")
                ) {
                    Icon(Icons.Default.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (discoveredTvs.isNotEmpty()) {
                            "Manual / Discovered TVs (${discoveredTvs.size})"
                        } else {
                            stringResource(R.string.tv_remote_manual_pair)
                        },
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Manual Connect & Discovered / Saved TVs fallback sheet
        AnimatedVisibility(
            visible = showFallbackSheet,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            ManualTvConnectionSheet(
                discoveredTvs = discoveredTvs,
                savedTvs = savedTvs,
                isDiscovering = isDiscovering,
                connectionState = connectionState,
                onConnectDiscovered = { tv, code ->
                    BeyondRemoteCoordinator.connectToDiscoveredTv(context, tv, code)
                },
                onConnectSaved = { saved ->
                    BeyondRemoteCoordinator.connectToSavedTv(context, saved)
                },
                onRemoveSaved = { tvId ->
                    BeyondRemoteCoordinator.removeSavedTv(context, tvId)
                },
                onConnectManual = { host, port, code ->
                    BeyondRemoteCoordinator.connectManual(context, host, port, code)
                },
                onBackToCamera = {
                    showFallbackSheet = false
                }
            )
        }

        // QR Account Sign-In Approval Dialog (shown only on beyond://auth?... scan)
        val authReq = pendingAuthRequest
        if (authReq != null) {
            QrAuthApprovalDialog(
                request = authReq,
                currentUser = currentUser,
                isBusy = isAuthApprovalBusy,
                errorMessage = authApprovalError,
                onApprove = {
                    isAuthApprovalBusy = true
                    authApprovalError = null
                    coroutineScope.launch {
                        val res = BeyondRemoteCoordinator.approveQrSignIn(context, authReq, currentUser)
                        isAuthApprovalBusy = false
                        res.onSuccess { msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            pendingAuthRequest = null
                        }.onFailure { err ->
                            authApprovalError = err.message ?: "Unable to approve TV sign-in"
                        }
                    }
                },
                onReject = {
                    isAuthApprovalBusy = true
                    coroutineScope.launch {
                        BeyondRemoteCoordinator.rejectQrSignIn(context, authReq)
                        isAuthApprovalBusy = false
                        pendingAuthRequest = null
                        Toast.makeText(context, "TV sign-in rejected", Toast.LENGTH_SHORT).show()
                    }
                },
                onSignInOnPhoneFirst = {
                    pendingAuthRequest = null
                    onSignInOnPhoneFirst()
                }
            )
        }
    }
}

@Composable
private fun ManualTvConnectionSheet(
    discoveredTvs: List<DiscoveredTvEndpoint>,
    savedTvs: List<SavedTvDevice>,
    isDiscovering: Boolean,
    connectionState: RemoteConnectionState,
    onConnectDiscovered: (DiscoveredTvEndpoint, String) -> Unit,
    onConnectSaved: (SavedTvDevice) -> Unit,
    onRemoveSaved: (String) -> Unit,
    onConnectManual: (String, Int, String) -> Unit,
    onBackToCamera: () -> Unit
) {
    var manualHost by remember { mutableStateOf("") }
    var manualPort by remember { mutableStateOf("") }
    var manualCode by remember { mutableStateOf("") }
    var selectedDiscoveredForCode by remember { mutableStateOf<DiscoveredTvEndpoint?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag("remote_manual_fallback_sheet")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Connect Over Wi-Fi",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            OutlinedButton(
                onClick = onBackToCamera,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                border = BorderStroke(1.dp, Color(0xFF424242)),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("manual_back_to_camera_button")
            ) {
                Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Scan QR")
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (savedTvs.isNotEmpty()) {
                item(key = "saved_header") {
                    Text(
                        text = "PAIRED BEYOND TVS",
                        color = Color(0xFF9F9F9F),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                }
                items(savedTvs, key = { "saved_${it.tvId}" }) { saved ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF141414))
                            .border(1.dp, Color(0xFF282828), RoundedCornerShape(12.dp))
                            .clickable { onConnectSaved(saved) }
                            .padding(12.dp)
                            .testTag("saved_tv_${saved.tvId}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Tv, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(saved.tvName, color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                            Text("${saved.host}:${saved.port}", color = Color(0xFF8C8C8C), fontSize = 12.sp)
                        }
                        IconButton(onClick = { onRemoveSaved(saved.tvId) }) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Forget TV", tint = Color(0xFFAAAAAA))
                        }
                    }
                }
            }

            item(key = "discovered_header") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "NEARBY BEYOND TVS (WI-FI)",
                        color = Color(0xFF9F9F9F),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        modifier = Modifier.weight(1f)
                    )
                    if (isDiscovering) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 1.8.dp, color = Color.White)
                    }
                }
            }

            if (discoveredTvs.isEmpty()) {
                item(key = "discovered_empty") {
                    Text(
                        text = "Searching local Wi-Fi for Beyond TVs… Make sure Beyond TV is open on the same Wi-Fi network.",
                        color = Color(0xFF7D7D7D),
                        fontSize = 13.sp
                    )
                }
            } else {
                items(discoveredTvs, key = { "nsd_${it.tvId}" }) { endpoint ->
                    val alreadyPaired = savedTvs.any { it.tvId == endpoint.tvId }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF141414))
                            .border(1.dp, Color(0xFF282828), RoundedCornerShape(12.dp))
                            .clickable {
                                if (alreadyPaired) {
                                    onConnectDiscovered(endpoint, "")
                                } else {
                                    selectedDiscoveredForCode = endpoint
                                    manualHost = endpoint.host
                                    manualPort = endpoint.port.toString()
                                }
                            }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Devices, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = endpoint.tvName,
                                color = Color.White,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (alreadyPaired) "Tap to reconnect · ${endpoint.host}:${endpoint.port}"
                                else "Tap to enter pairing code · ${endpoint.host}:${endpoint.port}",
                                color = Color(0xFF949494),
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            item(key = "manual_form") {
                HorizontalDivider(color = Color(0xFF222222))
                Spacer(modifier = Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Edit, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = selectedDiscoveredForCode?.let { "PAIR WITH ${it.tvName.uppercase()}" }
                            ?: "MANUAL IP & PAIRING CODE",
                        color = Color(0xFFB4B4B4),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))

                val fieldColors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.White,
                    unfocusedBorderColor = Color(0xFF3A3A3A),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedContainerColor = Color(0xFF101010),
                    unfocusedContainerColor = Color(0xFF101010)
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = manualHost,
                        onValueChange = { manualHost = it },
                        label = { Text("TV IP Address", color = Color(0xFF9E9E9E)) },
                        placeholder = { Text("192.168.1.42", color = Color(0xFF5E5E5E)) },
                        singleLine = true,
                        colors = fieldColors,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1.7f)
                            .testTag("manual_host_input")
                    )
                    OutlinedTextField(
                        value = manualPort,
                        onValueChange = { manualPort = it.filter(Char::isDigit) },
                        label = { Text("Port", color = Color(0xFF9E9E9E)) },
                        placeholder = { Text("8765", color = Color(0xFF5E5E5E)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        colors = fieldColors,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("manual_port_input")
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = manualCode,
                    onValueChange = { manualCode = it },
                    label = { Text("Pairing Code", color = Color(0xFF9E9E9E)) },
                    placeholder = { Text("Shown on Beyond TV", color = Color(0xFF5E5E5E)) },
                    singleLine = true,
                    colors = fieldColors,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("manual_code_input")
                )

                Spacer(modifier = Modifier.height(12.dp))

                val parsedPort = manualPort.trim().toIntOrNull() ?: 0
                val canSubmit = manualHost.trim().isNotBlank() && parsedPort in 1..65535 &&
                    connectionState !is RemoteConnectionState.Connecting

                Button(
                    onClick = {
                        val endpoint = selectedDiscoveredForCode
                        if (endpoint != null && endpoint.host == manualHost.trim() && endpoint.port == parsedPort) {
                            onConnectDiscovered(endpoint, manualCode.trim())
                        } else {
                            onConnectManual(manualHost.trim(), parsedPort, manualCode.trim())
                        }
                    },
                    enabled = canSubmit,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black,
                        disabledContainerColor = Color(0xFF333333),
                        disabledContentColor = Color(0xFF888888)
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("manual_connect_submit_button")
                ) {
                    Text("Connect", fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                }
            }
        }
    }
}
