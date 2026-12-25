package com.xaytag.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** [twice]: neues Passwort, zur Sicherheit zweimal. [onDone] liefert einen Fehler oder null. */
@Composable
fun PasswordDialog(title: String, note: String, action: String, twice: Boolean, onDismiss: () -> Unit, onDone: suspend (String) -> String?) {
    var one by remember { mutableStateOf("") }
    var two by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun done() {
        error = when {
            twice && one.length < 8 -> "Use at least 8 characters"
            twice && one != two -> "The two passwords are different"
            one.isEmpty() -> "Enter the password"
            else -> null
        }
        if (error != null || busy) return
        busy = true
        scope.launch {
            error = onDone(one)
            busy = false
            if (error == null) onDismiss()
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = {
            Column {
                Text(note)
                val keys = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)
                OutlinedTextField(one, { one = it }, Modifier.fillMaxWidth().padding(top = 12.dp), singleLine = true, label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = keys)
                if (twice) OutlinedTextField(two, { two = it }, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true, label = { Text("Repeat password") }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = keys)
                error?.let { Text(it, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.error) }
                if (busy) Box(Modifier.fillMaxWidth().padding(top = 12.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp)) }
            }
        },
        confirmButton = { TextButton(::done, enabled = !busy) { Text(action) } },
        dismissButton = { TextButton(onDismiss, enabled = !busy) { Text("Cancel") } },
    )
}
