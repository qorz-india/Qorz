package `in`.qorz.hero

import android.content.Context
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private val QorzUploadOrange = Color(0xFFE96A1A)
private val QorzUploadMuted = Color(0xFF85898D)

@Composable
fun QorzDocumentUploadButton(
    docType: String,
    label: String,
    uploadedPath: String,
    reviewStatus: String,
    onUploaded: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val activity = context as MainActivity
    val scope = rememberCoroutineScope()
    var previewBytes by remember { mutableStateOf<ByteArray?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }

    val documentPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            message = QorzI18n.t("Preparing image…")
            try {
                val image = withContext(Dispatchers.IO) {
                    QorzImageCompressor.compress(context.contentResolver, uri, QorzImageKind.DOCUMENT)
                }
                previewBytes = image.bytes
                message = QorzI18n.t("Image prepared · ") + (image.compressedBytes / 1024) + " KB"
            } catch (e: Exception) {
                message = QorzI18n.t(e.message ?: "Could not prepare image.")
            } finally { busy = false }
        }
    }
    val selfieCamera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        if (bitmap != null) scope.launch {
            busy = true
            message = QorzI18n.t("Preparing selfie…")
            try {
                val image = withContext(Dispatchers.IO) {
                    val output = java.io.ByteArrayOutputStream()
                    bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, output)
                    QorzImageCompressor.compressBytes(output.toByteArray(), QorzImageKind.SELFIE)
                }
                previewBytes = image.bytes
                message = QorzI18n.t("Selfie captured · ") + (image.compressedBytes / 1024) + " KB"
            } catch (e: Exception) {
                message = QorzI18n.t(e.message ?: "Could not prepare selfie.")
            } finally { busy = false }
        }
    }

    val statusText = when (reviewStatus.lowercase()) {
        "verified" -> "Verified"
        "rejected" -> "Rejected · Please re-upload"
        "pending" -> "Verification Pending"
        else -> if (uploadedPath.isNotBlank()) "Verification Pending" else "Not uploaded"
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
        Text(QorzI18n.t(label.uppercase()), color = QorzUploadMuted, fontSize = 11.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(QorzI18n.t(statusText), Modifier.weight(1f), color = if (reviewStatus == "verified") Color(0xFF27834A) else Color(0xFF303438), fontSize = 14.sp)
            OutlinedButton(onClick = { if (docType == "selfie") selfieCamera.launch(null) else documentPicker.launch("image/*") }, enabled = !busy) {
                Text(QorzI18n.t(if (uploadedPath.isNotBlank()) "REPLACE" else "UPLOAD"), color = QorzUploadOrange, fontSize = 12.sp)
            }
        }
        if (message.isNotBlank()) Text(QorzI18n.t(message), color = QorzUploadMuted, fontSize = 12.sp)
    }
    HorizontalDivider(color = Color(0xFFE4E5E7))

    previewBytes?.let { bytes ->
        val bitmap = remember(bytes) {
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }
        AlertDialog(
            onDismissRequest = { if (!busy) previewBytes = null },
            title = { Text(QorzI18n.t("Review image before upload")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (bitmap != null) Image(bitmap, null, if (docType == "selfie") Modifier.size(220.dp).clip(CircleShape) else Modifier.fillMaxWidth().heightIn(max = 280.dp))
                    Text(QorzI18n.t(label.uppercase()) + " · " + (bytes.size / 1024) + " KB", fontSize = 13.sp)
                    Text(QorzI18n.t("Check that the text and document details are clear. Your selfie is captured directly from the camera. Identity verification will continue after all documents are submitted."), fontSize = 11.sp)
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    scope.launch {
                        busy = true
                        message = QorzI18n.t("Uploading securely…")
                        try {
                            val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
                            val result = activity.authenticatedPost(
                                "/api/partner/native-document-upload",
                                JSONObject().put("doc_type", docType)
                                    .put("mime_type", "image/jpeg")
                                    .put("image_base64", encoded)
                            )
                            if (!result.ok) throw IllegalStateException(result.message)
                            message = QorzI18n.t(result.body.optString("message", "Uploaded. Verification Pending."))
                            previewBytes = null
                            onUploaded?.invoke()
                        } catch (e: Exception) {
                            message = QorzI18n.t(e.message ?: "Upload failed. Please try again.")
                        } finally {
                            busy = false
                        }
                    }
                }) { Text(QorzI18n.t(if (busy) "UPLOADING…" else "UPLOAD"), color = QorzUploadOrange) }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { previewBytes = null }) { Text(QorzI18n.t("CANCEL")) }
            },
            containerColor = Color.White
        )
    }
}
