package com.ahu.ahutong.ui.screen.main

import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.core.common.toUserMessage
import com.ahu.ahutong.data.grade.PostgraduateTranscriptLanguage
import com.ahu.ahutong.ui.components.AppTitleIconButton
import java.io.IOException
import kotlinx.coroutines.launch

@Composable
internal fun PostgraduateTranscriptPrintButton(
    fetch: suspend (PostgraduateTranscriptLanguage) -> AhuResult<ByteArray>
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }

    Box {
        AppTitleIconButton(
            onClick = { expanded = true },
            imageVector = Icons.Outlined.Print,
            contentDescription = "打印成绩单",
            loading = loading
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            PostgraduateTranscriptLanguage.entries.forEach { language ->
                val name = when (language) {
                    PostgraduateTranscriptLanguage.CHINESE -> "中文成绩单"
                    PostgraduateTranscriptLanguage.BILINGUAL -> "中英文成绩单"
                }
                DropdownMenuItem(
                    text = { Text("${name}打印") },
                    onClick = {
                        expanded = false
                        if (!loading) {
                            loading = true
                            scope.launch {
                                try {
                                    when (val result = fetch(language)) {
                                        is AhuResult.Success -> {
                                            val job = runCatching {
                                                context.getSystemService(PrintManager::class.java)?.print(
                                                    name,
                                                    TranscriptPrintAdapter(name, result.value),
                                                    null
                                                )
                                            }.getOrNull()
                                            if (job == null) {
                                                Toast.makeText(context, "无法打开系统打印", Toast.LENGTH_LONG).show()
                                            }
                                        }
                                        is AhuResult.Failure -> Toast.makeText(
                                            context, result.error.toUserMessage(), Toast.LENGTH_LONG
                                        ).show()
                                    }
                                } finally {
                                    loading = false
                                }
                            }
                        }
                    }
                )
            }
        }
    }
}

private class TranscriptPrintAdapter(name: String, private val pdf: ByteArray) : PrintDocumentAdapter() {
    private val document = PrintDocumentInfo.Builder("$name.pdf").build()

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal,
        callback: LayoutResultCallback,
        extras: Bundle?
    ) {
        if (cancellationSignal.isCanceled) callback.onLayoutCancelled()
        else callback.onLayoutFinished(document, false)
    }

    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal,
        callback: WriteResultCallback
    ) {
        Thread {
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(destination).use { output ->
                    if (!cancellationSignal.isCanceled) output.write(pdf)
                }
            } catch (error: IOException) {
                if (cancellationSignal.isCanceled) callback.onWriteCancelled()
                else callback.onWriteFailed("无法写入成绩单")
                return@Thread
            }
            if (cancellationSignal.isCanceled) callback.onWriteCancelled()
            else callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        }.start()
    }
}
