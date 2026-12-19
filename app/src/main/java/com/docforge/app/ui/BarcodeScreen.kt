package com.docforge.app.ui

import androidx.compose.material3.ExperimentalMaterial3Api

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.docforge.app.pdf.BarcodeTools
import com.google.zxing.BarcodeFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BarcodeScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var content by remember { mutableStateOf(TextFieldValue("")) }
    var format by remember { mutableStateOf(BarcodeFormat.QR_CODE) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var decoded by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        val bmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
        decoded = bmp?.let { BarcodeTools.decode(it) }
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Barcode & QR") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
        })
    }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(content, { content = it }, label = { Text("Content") }, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = format == BarcodeFormat.QR_CODE, onClick = { format = BarcodeFormat.QR_CODE }, label = { Text("QR") })
                FilterChip(selected = format == BarcodeFormat.CODE_128, onClick = { format = BarcodeFormat.CODE_128 }, label = { Text("Code128") })
                FilterChip(selected = format == BarcodeFormat.EAN_13, onClick = { format = BarcodeFormat.EAN_13 }, label = { Text("EAN-13") })
            }
            Button(onClick = { bitmap = BarcodeTools.generate(content.text, format) }) { Text("Generate") }
            bitmap?.let { Image(it.asImageBitmap(), contentDescription = "Code", modifier = Modifier.size(180.dp)) }
            Divider()
            Button(onClick = { picker.launch("image/*") }) { Text("Scan from image") }
            decoded?.let { Text("Decoded: $it") }
        }
    }
}