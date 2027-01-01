package com.amyrax.app.settings

import java.io.OutputStream

internal object DirectDomainExport {
    const val FILE_NAME = "amyrax-direct-domains.txt"
    const val MIME_TYPE = "text/plain"

    fun write(hosts: List<String>, output: OutputStream) {
        output.bufferedWriter(Charsets.UTF_8).use { writer ->
            hosts.forEachIndexed { index, host ->
                if (index > 0) writer.write("\n")
                writer.write(host)
            }
        }
    }

    fun clipboardText(hosts: List<String>): String? {
        val text = hosts.joinToString("\n")
        if (text.length > DirectDomainImport.MAX_CLIPBOARD_BYTES) return null
        return text.takeIf { it.toByteArray(Charsets.UTF_8).size <= DirectDomainImport.MAX_CLIPBOARD_BYTES }
    }
}
