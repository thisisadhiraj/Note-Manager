package com.infogiant.notemanager.ui.settings

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.Scope
import com.google.api.services.drive.DriveScopes
import com.infogiant.notemanager.ui.theme.BrandThemeColor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    biometricEnabled: Boolean,
    onBiometricChanged: (Boolean) -> Unit,
    autoLockBg: Boolean,
    onAutoLockBgChanged: (Boolean) -> Unit,
    darkMode: Boolean,
    onDarkModeChanged: (Boolean) -> Unit,
    selectedColor: BrandThemeColor,
    onColorChanged: (BrandThemeColor) -> Unit,
    onManualSync: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var signedInEmail by remember {
        mutableStateOf(GoogleSignIn.getLastSignedInAccount(context)?.email)
    }

    val googleSignInLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            signedInEmail = GoogleSignIn.getLastSignedInAccount(context)?.email
        }
    }

    BackHandler { onBack() }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("NoteManager Settings") }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ListItem(
                headlineContent = { Text("Biometric Authentication") },
                supportingContent = { Text("Require fingerprint, face, or device PIN for locked notes") },
                trailingContent = {
                    Switch(checked = biometricEnabled, onCheckedChange = onBiometricChanged)
                }
            )
            ListItem(
                headlineContent = { Text("Auto-Lock on Background") },
                supportingContent = { Text("Automatically re-lock private notes when leaving the app") },
                trailingContent = {
                    Switch(checked = autoLockBg, onCheckedChange = onAutoLockBgChanged)
                }
            )
            ListItem(
                headlineContent = { Text("Dark Mode") },
                supportingContent = { Text("Enhanced readability with adaptive pastel note tones") },
                trailingContent = {
                    Switch(checked = darkMode, onCheckedChange = onDarkModeChanged)
                }
            )
            Text("Theme Accent (Turquoise · Blues · Maroon)", style = MaterialTheme.typography.titleSmall)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(BrandThemeColor.entries) { palette ->
                    FilterChip(
                        selected = palette == selectedColor,
                        onClick = { onColorChanged(palette) },
                        label = { Text(palette.label) }
                    )
                }
            }

            HorizontalDivider()
            Text("Manual Google Drive Sync (drive.file)", style = MaterialTheme.typography.titleSmall)
            Text(
                text = signedInEmail?.let { "Connected: $it" } ?: "Not signed in to Google Drive",
                style = MaterialTheme.typography.bodySmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                        .requestEmail()
                        .requestScopes(Scope(DriveScopes.DRIVE_FILE))
                        .build()
                    googleSignInLauncher.launch(GoogleSignIn.getClient(context, gso).signInIntent)
                }) {
                    Text(if (signedInEmail == null) "Connect Google Account" else "Switch Account")
                }
                Button(onClick = onManualSync) {
                    Text("Sync Now")
                }
            }
        }
    }
}
