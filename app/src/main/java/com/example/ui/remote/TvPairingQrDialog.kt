package com.example.ui.remote

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import com.example.R
import com.example.remote.AuthorizedRemoteClient
import com.example.remote.BeyondRemoteCoordinator
import com.example.remote.QrCodeCodec
import com.example.remote.RemoteQrPayload
import com.example.remote.TvQrAuthStatus
import com.example.ui.tv.tvFocusable
import com.google.firebase.auth.FirebaseUser

enum class TvQrOverlayMode {
    PAIR_REMOTE,
    SIGN_IN_WITH_PHONE
}

@Composable
fun TvPairingQrDialog(
    initialMode: TvQrOverlayMode = TvQrOverlayMode.PAIR_REMOTE,
    signedInUserEmail: String? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var mode by remember(initialMode) { mutableStateOf(initialMode) }
    var pairNonce by remember { mutableIntStateOf(0) }
    var authNonce by remember { mutableIntStateOf(0) }

    val authorizedClients by BeyondRemoteCoordinator.tvAuthorizedClientsFlow(context).collectAsState()
    val connectedCount by BeyondRemoteCoordinator.tvConnectedCountFlow(context).collectAsState()
    val tvAuthStatus by BeyondRemoteCoordinator.tvAuthStatusFlow(context).collectAsState()

    var pairInvite by remember { mutableStateOf<RemoteQrPayload.PairInvite?>(null) }
    var pairBitmap by remember { mutableStateOf<Bitmap?>(null) }

    var authRequest by remember { mutableStateOf<RemoteQrPayload.AuthSignInRequest?>(null) }
    var authBitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(mode, pairNonce) {
        if (mode == TvQrOverlayMode.PAIR_REMOTE) {
            val invite = BeyondRemoteCoordinator.currentPairInvite(
                context = context,
                forceRegenerate = pairNonce > 0
            )
            pairInvite = invite
            pairBitmap = runCatching {
                QrCodeCodec.generateQrBitmap(invite.toUriString(), sizePx = 560)
            }.getOrNull()
        }
    }

    LaunchedEffect(mode, authNonce) {
        if (mode == TvQrOverlayMode.SIGN_IN_WITH_PHONE) {
            val req = BeyondRemoteCoordinator.startSignInQrSession(context)
            authRequest = req
            authBitmap = runCatching {
                QrCodeCodec.generateQrBitmap(req.toUriString(), sizePx = 560)
            }.getOrNull()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            BeyondRemoteCoordinator.resetSignInQrSession(context)
        }
    }

    BackHandler(onBack = onDismiss)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF000000))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp)
            .testTag(
                if (mode == TvQrOverlayMode.PAIR_REMOTE) "tv_pair_qr_dialog"
                else "tv_auth_qr_dialog"
            )
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF161616))
                            .border(1.dp, Color(0xFF2E2E2E), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (mode == TvQrOverlayMode.PAIR_REMOTE) Icons.Default.QrCode2 else Icons.Default.Security,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = if (mode == TvQrOverlayMode.PAIR_REMOTE) {
                                stringResource(R.string.tv_pair_qr_title)
                            } else {
                                stringResource(R.string.tv_auth_qr_title)
                            },
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (mode == TvQrOverlayMode.PAIR_REMOTE) {
                                "$connectedCount remote(s) connected over local Wi-Fi"
                            } else {
                                signedInUserEmail?.let { "Currently signed in: $it" }
                                    ?: "Scan with your phone's Beyond TV Remote scanner"
                            },
                            color = Color(0xFFA8A8A8),
                            fontSize = 12.5.sp
                        )
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(Color(0xFF1A1A1A))
                        .tvFocusable(shape = CircleShape)
                        .testTag("tv_qr_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = Color.White
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Mode switcher tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF141414))
                    .border(1.dp, Color(0xFF262626), RoundedCornerShape(12.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    TvQrOverlayMode.PAIR_REMOTE to stringResource(R.string.tv_pair_qr_title),
                    TvQrOverlayMode.SIGN_IN_WITH_PHONE to stringResource(R.string.tv_auth_qr_title)
                ).forEach { (tabMode, label) ->
                    val selected = mode == tabMode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (selected) Color.White else Color.Transparent)
                            .tvFocusable(shape = RoundedCornerShape(9.dp))
                            .clickable { mode = tabMode }
                            .padding(vertical = 10.dp)
                            .testTag(
                                if (tabMode == TvQrOverlayMode.PAIR_REMOTE) "tv_qr_tab_pair"
                                else "tv_qr_tab_auth"
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (selected) Color.Black else Color(0xFFC2C2C2),
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item(key = "qr_card") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xFF111111))
                            .border(1.dp, Color(0xFF262626), RoundedCornerShape(18.dp))
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val activeBmp = if (mode == TvQrOverlayMode.PAIR_REMOTE) pairBitmap else authBitmap

                        if (mode == TvQrOverlayMode.SIGN_IN_WITH_PHONE && tvAuthStatus is TvQrAuthStatus.Approved) {
                            val approved = tvAuthStatus as TvQrAuthStatus.Approved
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Approved",
                                tint = Color.White,
                                modifier = Modifier.size(64.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Signed in as ${approved.accountDisplay}",
                                color = Color.White,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Your Beyond account is now active on this TV.",
                                color = Color(0xFFA8A8A8),
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center
                            )
                        } else if (activeBmp != null) {
                            Box(
                                modifier = Modifier
                                    .size(230.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.White)
                                    .padding(12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    bitmap = activeBmp.asImageBitmap(),
                                    contentDescription = if (mode == TvQrOverlayMode.PAIR_REMOTE) {
                                        "Beyond TV Remote Pairing QR Code"
                                    } else {
                                        "Beyond TV Account Sign-In QR Code"
                                    },
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("tv_qr_code_image")
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier.size(230.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        if (mode == TvQrOverlayMode.PAIR_REMOTE) {
                            val invite = pairInvite
                            if (invite != null) {
                                Text(
                                    text = "Manual Code: ${invite.pairingCode}",
                                    color = Color.White,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Wi-Fi Endpoint: ${invite.host}:${invite.port}",
                                    color = Color(0xFFA0A0A0),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.5.sp
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Open Beyond on your phone -> tap TV Remote -> scan this single-use QR code.",
                                    color = Color(0xFFA8A8A8),
                                    fontSize = 12.5.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                            OutlinedButton(
                                onClick = { pairNonce += 1 },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                border = BorderStroke(1.dp, Color(0xFF404040)),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .tvFocusable(shape = RoundedCornerShape(10.dp))
                                    .testTag("tv_regenerate_pair_qr_button")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Generate New QR", fontWeight = FontWeight.SemiBold)
                            }
                        } else {
                            val statusText = when (val st = tvAuthStatus) {
                                is TvQrAuthStatus.Idle,
                                is TvQrAuthStatus.WaitingForPhoneScan ->
                                    "Waiting for scan and explicit phone approval. Passwords and credentials are never placed inside the QR code."
                                is TvQrAuthStatus.Authenticating ->
                                    "Verifying encrypted credential…"
                                is TvQrAuthStatus.Approved ->
                                    "Signed in as ${st.accountDisplay}"
                                is TvQrAuthStatus.Rejected ->
                                    st.reason
                                is TvQrAuthStatus.Error ->
                                    st.message
                            }
                            Text(
                                text = statusText,
                                color = if (tvAuthStatus is TvQrAuthStatus.Error || tvAuthStatus is TvQrAuthStatus.Rejected) {
                                    Color(0xFFE0E0E0)
                                } else {
                                    Color(0xFFA8A8A8)
                                },
                                fontSize = 12.5.sp,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            OutlinedButton(
                                onClick = { authNonce += 1 },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                border = BorderStroke(1.dp, Color(0xFF404040)),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .tvFocusable(shape = RoundedCornerShape(10.dp))
                                    .testTag("tv_regenerate_auth_qr_button")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Refresh Sign-In QR", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                if (mode == TvQrOverlayMode.PAIR_REMOTE) {
                    item(key = "authorized_header") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Devices,
                                contentDescription = null,
                                tint = Color(0xFFB5B5B5),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "AUTHORIZED PHONES (${authorizedClients.size})",
                                color = Color(0xFFB5B5B5),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                        }
                    }

                    if (authorizedClients.isEmpty()) {
                        item(key = "authorized_empty") {
                            Text(
                                text = "No phones paired yet. Scan the QR code above to connect your first phone.",
                                color = Color(0xFF7A7A7A),
                                fontSize = 13.sp,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }
                    } else {
                        items(authorizedClients, key = { it.clientId }) { client ->
                            AuthorizedClientRow(
                                client = client,
                                onRevoke = {
                                    BeyondRemoteCoordinator.revokeAuthorizedClient(context, client.clientId)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuthorizedClientRow(
    client: AuthorizedRemoteClient,
    onRevoke: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF141414))
            .border(1.dp, Color(0xFF282828), RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(if (client.isCurrentlyOnline) Color.White else Color(0xFF4D4D4D))
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = client.clientName,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (client.isCurrentlyOnline) "Online now" else "Authorized device",
                color = Color(0xFF999999),
                fontSize = 12.sp
            )
        }
        IconButton(
            onClick = onRevoke,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .tvFocusable(shape = CircleShape)
                .testTag("revoke_client_${client.clientId}")
        ) {
            Icon(
                imageVector = Icons.Default.DeleteOutline,
                contentDescription = "Revoke ${client.clientName}",
                tint = Color(0xFFD0D0D0)
            )
        }
    }
}

@Composable
fun QrAuthApprovalDialog(
    request: RemoteQrPayload.AuthSignInRequest,
    currentUser: FirebaseUser?,
    isBusy: Boolean,
    errorMessage: String?,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onSignInOnPhoneFirst: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xEB000000))
            .padding(24.dp)
            .testTag("qr_auth_approval_dialog"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF111111))
                .border(1.dp, Color(0xFF303030), RoundedCornerShape(20.dp))
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1E1E1E))
                    .border(1.dp, Color(0xFF3A3A3A), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Tv,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = stringResource(R.string.tv_auth_approve_title),
                color = Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "Approve signing into \"${request.tvName}\" using your Beyond account on this phone.",
                color = Color(0xFFB5B5B5),
                fontSize = 13.5.sp,
                textAlign = TextAlign.Center,
                lineHeight = 19.sp
            )

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = Color(0xFF262626))
            Spacer(modifier = Modifier.height(14.dp))

            if (currentUser != null) {
                Text(
                    text = currentUser.displayName?.takeIf { it.isNotBlank() } ?: "Google Account",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                if (!currentUser.email.isNullOrBlank()) {
                    Text(
                        text = currentUser.email.orEmpty(),
                        color = Color(0xFF9E9E9E),
                        fontSize = 12.5.sp
                    )
                }
            } else {
                Text(
                    text = "You need to be signed in on this phone first before approving a TV sign-in.",
                    color = Color(0xFFDADADA),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
            }

            if (!errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = errorMessage,
                    color = Color.White,
                    fontSize = 12.5.sp,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            if (currentUser != null) {
                Button(
                    onClick = onApprove,
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black,
                        disabledContainerColor = Color(0xFF666666),
                        disabledContentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("qr_auth_approve_button")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = Color.Black,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = stringResource(R.string.tv_auth_approve_button),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            } else {
                Button(
                    onClick = onSignInOnPhoneFirst,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("qr_auth_sign_in_phone_button")
                ) {
                    Text(
                        text = "Sign In on Phone First",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedButton(
                onClick = onReject,
                enabled = !isBusy,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                border = BorderStroke(1.dp, Color(0xFF3C3C3C)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("qr_auth_reject_button")
            ) {
                Text(
                    text = stringResource(R.string.tv_auth_reject_button),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
            }
        }
    }
}
