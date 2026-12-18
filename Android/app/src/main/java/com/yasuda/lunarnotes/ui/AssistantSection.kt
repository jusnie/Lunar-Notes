package com.yasuda.lunarnotes.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.yasuda.lunarnotes.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The assistant sends only the text entered here, when Test or Ask is pressed. */
@Composable
internal fun AssistantSection() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("assistant", 0) }
    val secrets = remember { AssistantSecrets(context) }
    var provider by remember { mutableStateOf(runCatching { Provider.valueOf(prefs.getString("provider", "OPEN_AI")!!) }.getOrDefault(Provider.OPEN_AI)) }
    var address by remember { mutableStateOf(prefs.getString("address", "") ?: "") }
    var model by remember { mutableStateOf(prefs.getString("model", provider.defaultModel) ?: provider.defaultModel) }
    var wire by remember { mutableStateOf(runCatching { CustomServer.Wire.valueOf(prefs.getString("wire", "AUTO")!!) }.getOrDefault(CustomServer.Wire.AUTO)) }
    var secretError by remember { mutableStateOf<String?>(null) }
    var key by remember { mutableStateOf(runCatching { secrets.read(provider.name) }.getOrElse { secretError = "Couldn't read the saved key. Enter it again."; "" }) }
    var notes by remember { mutableStateOf("") }
    var question by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun save(): Boolean = try {
        secrets.write(provider.name, key)
        prefs.edit().putString("provider", provider.name).putString("address", address.trim())
            .putString("model", model.trim()).putString("wire", wire.name).apply()
        secretError = null
        true
    } catch (e: Exception) {
        secretError = "Couldn't save the key securely on this device."
        false
    }
    fun send(test: Boolean) {
        if (model.isBlank()) { result = "Enter a model name."; return }
        if (!provider.isCustom && key.isBlank()) { result = "Enter an API key."; return }
        val base = if (provider.isCustom) CustomServer.base(address) else null
        if (provider.isCustom && base == null) { result = "Enter a valid server address."; return }
        if (!test && question.isBlank()) { result = "Enter a question."; return }
        if (!save()) return
        val client = CloudAssistant(provider, key.trim(), model.trim(), base, wire)
        val request = AssistantRequest(Task.EXPLAIN, notes, question = question)
        busy = true
        result = if (test) "Testing…" else "Asking…"
        scope.launch {
            result = withContext(Dispatchers.IO) {
                try {
                    if (test) "Working: ${client.test()}" else client.answer(request).lines.joinToString("\n")
                } catch (e: Exception) { e.message ?: "Couldn't complete the request." }
            }
            busy = false
        }
    }

    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Assistant", style = MaterialTheme.typography.titleLarge)
        Text("Choose your provider. Test sends a short test message; Ask sends only the notes and question entered below.")
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Provider.entries.forEach { choice ->
                TextButton(onClick = { provider = choice; model = choice.defaultModel; key = runCatching { secrets.read(choice.name) }.getOrElse { secretError = "Couldn't read the saved key. Enter it again."; "" } }, enabled = !busy) {
                    Text(if (provider == choice) "✓ ${choice.label}" else choice.label)
                }
            }
        }
        if (provider.isCustom) {
            OutlinedTextField(address, { address = it }, label = { Text("Server address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("HTTP sends your key and notes unencrypted. Use HTTPS unless you trust the network.", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                CustomServer.Wire.entries.forEach { choice ->
                    TextButton(onClick = { wire = choice }, enabled = !busy) { Text(if (wire == choice) "✓ ${choice.label}" else choice.label) }
                }
            }
        }
        OutlinedTextField(model, { model = it }, label = { Text("Model") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(key, { key = it }, label = { Text("API key (${provider.keyHint})") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        secretError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Row {
            TextButton(onClick = { if (save()) result = "Settings saved." }, enabled = !busy) { Text("Save") }
            TextButton(onClick = { send(true) }, enabled = !busy) { Text("Test") }
        }
        Text("Ask a question", style = MaterialTheme.typography.titleMedium)
        Text("Handwriting isn't transcribed yet. Paste or type the notes you want to share.", style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(notes, { notes = it }, label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
        OutlinedTextField(question, { question = it }, label = { Text("Question") }, modifier = Modifier.fillMaxWidth())
        Button(onClick = { send(false) }, enabled = !busy) { Text("Ask") }
        if (result.isNotEmpty()) Text(result, modifier = Modifier.fillMaxWidth())
    }
}
