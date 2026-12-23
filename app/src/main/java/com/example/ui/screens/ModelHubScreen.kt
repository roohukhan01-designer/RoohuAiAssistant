package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.core.SecureCredentialVault
import com.example.data.AiProviderEntity
import com.example.ui.components.PanelCard
import com.example.ui.components.StatusPill
import com.example.ui.components.SubScreenTopBar
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning

@Composable
fun ModelHubScreen(
    providers: List<AiProviderEntity>,
    activeProviderId: String,
    testingProviderId: String?,
    vault: SecureCredentialVault,
    onBack: () -> Unit,
    onActivateProvider: (providerId: String, modelId: String) -> Unit,
    onSaveConfig: (AiProviderEntity, baseUrl: String, modelId: String, newKey: String?, enabled: Boolean) -> Unit,
    onRemoveKey: (AiProviderEntity) -> Unit,
    onTestConnection: (AiProviderEntity) -> Unit,
) {
    BackHandler(onBack = onBack)
    var editingProvider by remember { mutableStateOf<AiProviderEntity?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
        ) {
            SubScreenTopBar(
                title = "Model Hub",
                subtitle = "Adapters, Keystore vault & connection tests",
                onBack = onBack
            )

            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    PanelCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.Key,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "API keys are encrypted in Android Keystore (AES-GCM), never logged, never stored in Room, and excluded from JSON backups.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                items(providers, key = { it.id }) { provider ->
                    val isActive = provider.id == activeProviderId
                    val isTesting = testingProviderId == provider.id
                    val keyHint = if (provider.credentialRef.isNotBlank()) {
                        vault.getMaskedHint(provider.credentialRef)
                    } else null
                    val statusColor = when (provider.lastTestStatus) {
                        "ok", "ready" -> StatusSuccess
                        "failed" -> StatusError
                        else -> StatusWarning
                    }

                    PanelCard(
                        borderColor = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = provider.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Model: ${provider.selectedModel}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(
                                text = provider.lastTestStatus.uppercase(),
                                color = statusColor
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusPill(
                                text = provider.privacyMode,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            StatusPill(
                                text = provider.costTier,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        if (!keyHint.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Keystore secret: $keyHint",
                                style = MaterialTheme.typography.labelSmall,
                                color = StatusSuccess
                            )
                        }

                        if (provider.lastTestMessage.isNotBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = provider.lastTestMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onTestConnection(provider) },
                                enabled = !isTesting,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("test_provider_${provider.id}")
                            ) {
                                if (isTesting) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Test")
                            }
                            if (provider.id != "firebase_gemini") {
                                OutlinedButton(
                                    onClick = { editingProvider = provider },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Configure")
                                }
                            }
                            Button(
                                onClick = { onActivateProvider(provider.id, provider.selectedModel) },
                                enabled = !isActive,
                                modifier = Modifier.weight(1f)
                            ) {
                                if (isActive) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Active")
                                } else {
                                    Text("Use")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingProvider?.let { prov ->
        ProviderConfigDialog(
            provider = prov,
            existingHint = vault.getMaskedHint(prov.credentialRef),
            onDismiss = { editingProvider = null },
            onSave = { baseUrl, modelId, newKey, enabled ->
                onSaveConfig(prov, baseUrl, modelId, newKey, enabled)
                editingProvider = null
            },
            onRemoveKey = {
                onRemoveKey(prov)
                editingProvider = null
            }
        )
    }
}

@Composable
private fun ProviderConfigDialog(
    provider: AiProviderEntity,
    existingHint: String?,
    onDismiss: () -> Unit,
    onSave: (baseUrl: String, modelId: String, newKey: String?, enabled: Boolean) -> Unit,
    onRemoveKey: () -> Unit
) {
    var baseUrl by remember { mutableStateOf(provider.baseUrl) }
    var modelId by remember { mutableStateOf(provider.selectedModel) }
    var apiKey by remember { mutableStateOf("") }
    var enabled by remember { mutableStateOf(provider.enabled) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Configure ${provider.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Base URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = modelId,
                    onValueChange = { modelId = it },
                    label = { Text("Model ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (provider.credentialRef.isNotBlank()) {
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = {
                            Text(if (existingHint != null) "Replace API key ($existingHint)" else "API Key")
                        },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (existingHint != null) {
                        TextButton(onClick = onRemoveKey) {
                            Text("Remove stored key", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Enabled in router", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(baseUrl, modelId, apiKey.ifBlank { null }, enabled) },
                enabled = baseUrl.isNotBlank() && modelId.isNotBlank()
            ) {
                Text("Save securely")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
