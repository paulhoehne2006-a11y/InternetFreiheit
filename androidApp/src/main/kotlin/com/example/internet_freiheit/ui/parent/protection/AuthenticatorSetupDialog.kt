package com.example.internet_freiheit.ui.parent.protection

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.internet_freiheit.R
import com.example.internet_freiheit.domain.security.PinPolicy
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

data class AuthenticatorSetupDialogState(
    val key: String,
    val formattedKey: String,
    val uri: String,
    val isSaving: Boolean = false,
    val wrongCode: Boolean = false,
)

/** Shows the authenticator secret as QR code and key, then asks for a first code to confirm it. */
@Composable
internal fun AuthenticatorSetupDialog(
    state: AuthenticatorSetupDialogState,
    onConfirm: (code: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var code by remember { mutableStateOf("") }
    val qr = remember(state.uri) { qrBitmap(state.uri) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.QrCode2, contentDescription = null) },
        title = { Text(stringResource(R.string.authenticator_setup_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.authenticator_setup_body), style = MaterialTheme.typography.bodyMedium)
                Image(
                    bitmap = qr.asImageBitmap(),
                    contentDescription = stringResource(R.string.authenticator_setup_qr_description),
                    filterQuality = FilterQuality.None,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(220.dp)
                        .background(Color.White)
                        .padding(8.dp),
                )
                Text(stringResource(R.string.authenticator_setup_key), style = MaterialTheme.typography.labelMedium)
                SelectionContainer {
                    Text(state.formattedKey, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
                }
                OutlinedTextField(
                    value = code,
                    onValueChange = { value -> code = value.filter(Char::isDigit).take(PinPolicy.AUTHENTICATOR_CODE_LENGTH) },
                    label = { Text(stringResource(R.string.authenticator_setup_code_field)) },
                    singleLine = true,
                    isError = state.wrongCode,
                    supportingText = if (state.wrongCode) {
                        { Text(stringResource(R.string.authenticator_setup_wrong_code)) }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(code) },
                enabled = !state.isSaving && code.length == PinPolicy.AUTHENTICATOR_CODE_LENGTH,
            ) { Text(stringResource(R.string.authenticator_setup_confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** One pixel per QR module; scaled up without smoothing when drawn. */
private fun qrBitmap(content: String): Bitmap {
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0))
    val pixels = IntArray(matrix.width * matrix.height) { index ->
        if (matrix.get(index % matrix.width, index / matrix.width)) android.graphics.Color.BLACK else android.graphics.Color.WHITE
    }
    return Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
}
