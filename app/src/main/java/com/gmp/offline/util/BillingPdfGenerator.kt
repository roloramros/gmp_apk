package com.gmp.offline.util

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.gmp.offline.data.local.entities.JobEntity
import com.gmp.offline.data.local.entities.JobMaterialEntity
import com.gmp.offline.data.local.entities.MaterialEntity
import com.gmp.offline.data.local.entities.QuoteEntity
import com.gmp.offline.data.local.entities.QuoteItemEntity
import java.io.File
import java.io.FileOutputStream
import java.math.BigDecimal
import java.math.RoundingMode

object BillingPdfGenerator {
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 28f
    private const val CUSTOM_UNIT_SEPARATOR = "|||unit:"

    private const val TABLE_X_1 = MARGIN
    // Columnas: Material | Cantidad | Unidad | Precio unit. | Subtotal
    private const val TABLE_X_2 = 232f
    private const val TABLE_X_3 = 298f
    private const val TABLE_X_4 = 372f
    private const val TABLE_X_5 = 472f
    private const val TABLE_RIGHT = PAGE_WIDTH - MARGIN
    private const val TABLE_HEADER_HEIGHT = 24f
    private const val TABLE_ROW_HEIGHT = 23f
    private const val NOTE_LINE_HEIGHT = 14f

    // Nota obligatoria al pie de toda cotización.
    const val QUOTE_DISCLAIMER =
        "Nota: Esta es una cotización inicial. El precio final de la facturación irá en " +
            "dependencia de los gastos reales en la instalación."

    private data class PdfRow(val name: String, val unit: String, val quantity: BigDecimal, val unitPrice: BigDecimal)

    private data class PdfData(
        val documentTitle: String,
        val subtitle: String,
        val clientLines: List<Pair<String, String?>>,
        val rows: List<PdfRow>,
        val total: BigDecimal,
        val totalLabel: String,
        val closingNote: String?,
    )

    // Factura de un trabajo (flujo original: se genera al facturar).
    fun saveToDownloads(
        context: Context,
        job: JobEntity,
        materials: List<JobMaterialEntity>,
        catalog: List<MaterialEntity>,
        totalAmount: String,
    ): Result<String> = runCatching {
        val fileName = "Factura_${safeName(job.clientName ?: job.title, "montaje")}_${job.uuid.take(8)}.pdf"
        writeToDownloads(context, fileName, buildDocument(jobData(job, materials, catalog, totalAmount)))
    }

    // Cotización previa: mismo formato que la factura, con título
    // "Cotización" y la nota de cotización inicial al final.
    fun saveQuoteToDownloads(
        context: Context,
        quote: QuoteEntity,
        items: List<QuoteItemEntity>,
    ): Result<String> = runCatching {
        writeToDownloads(context, quoteFileName(quote), buildDocument(quoteData(quote, items)))
    }

    // Genera el PDF de la cotización en la caché de la app y devuelve un Uri
    // de FileProvider para mandarlo por WhatsApp/correo con ACTION_SEND.
    fun createQuoteShareUri(
        context: Context,
        quote: QuoteEntity,
        items: List<QuoteItemEntity>,
    ): Result<Uri> = runCatching {
        val dir = File(context.cacheDir, "shared_pdfs")
        if (!dir.exists() && !dir.mkdirs()) error("No se pudo preparar el PDF para compartir.")
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, quoteFileName(quote))
        val document = buildDocument(quoteData(quote, items))
        try {
            FileOutputStream(file).use { document.writeTo(it) }
        } finally {
            document.close()
        }
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    private fun quoteFileName(quote: QuoteEntity): String =
        "Cotizacion_${safeName(quote.clientName.ifBlank { quote.title }, "cliente")}_${quote.uuid.take(8)}.pdf"

    private fun safeName(value: String?, fallback: String): String =
        value.orEmpty().ifBlank { fallback }
            .replace(Regex("[^A-Za-z0-9áéíóúÁÉÍÓÚñÑ _-]"), "")
            .trim()
            .replace(Regex("\\s+"), "_")
            .ifBlank { fallback }

    private fun writeToDownloads(context: Context, fileName: String, document: PdfDocument): String {
        try {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/GM Pro")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("No se pudo crear el archivo en Descargas.")
                resolver.openOutputStream(uri)?.use { document.writeTo(it) }
                    ?: error("No se pudo abrir el archivo PDF.")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                "Descargas/GM Pro/$fileName"
            } else {
                val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "GM Pro")
                if (!dir.exists() && !dir.mkdirs()) error("No se pudo crear la carpeta de descargas.")
                val file = File(dir, fileName)
                FileOutputStream(file).use { document.writeTo(it) }
                file.absolutePath
            }
        } finally {
            document.close()
        }
    }

    private fun jobData(
        job: JobEntity,
        materials: List<JobMaterialEntity>,
        catalog: List<MaterialEntity>,
        totalAmount: String,
    ): PdfData {
        val catalogByUuid = catalog.associateBy { it.uuid }
        val rows = materials.map { item ->
            val catalogMaterial = item.materialUuid?.let { catalogByUuid[it] }
            val custom = parseCustom(item.freeTextDescription.orEmpty())
            PdfRow(
                name = catalogMaterial?.name ?: custom.first.ifBlank { "Material" },
                unit = catalogMaterial?.unit?.trim().orEmpty().ifBlank { custom.second.trim() },
                quantity = item.quantity.toBigDecimalOrNull() ?: BigDecimal.ZERO,
                unitPrice = item.unitPrice?.toBigDecimalOrNull() ?: BigDecimal.ZERO,
            )
        }.sortedBy { it.name }
        return PdfData(
            documentTitle = "Factura de servicio",
            subtitle = job.title.trim().takeIf { it.isNotBlank() } ?: "Montaje",
            clientLines = listOf(
                "Cliente" to (job.clientName ?: job.title),
                "CI" to job.clientCi,
                "Teléfono" to job.clientPhone,
                "Dirección" to job.address,
                "Fecha de montaje" to job.scheduledAt?.take(10),
            ),
            rows = rows,
            total = totalAmount.toBigDecimalOrNull() ?: BigDecimal.ZERO,
            totalLabel = "Total a Pagar:",
            closingNote = null,
        )
    }

    private fun quoteData(quote: QuoteEntity, items: List<QuoteItemEntity>): PdfData {
        val rows = items.sortedBy { it.position }.map {
            PdfRow(
                name = it.description.ifBlank { "Material" },
                unit = it.unit?.trim().orEmpty(),
                quantity = it.quantity.toBigDecimalOrNull() ?: BigDecimal.ZERO,
                unitPrice = it.unitPrice.toBigDecimalOrNull() ?: BigDecimal.ZERO,
            )
        }
        val total = rows.fold(BigDecimal.ZERO) { acc, row ->
            acc + row.quantity.multiply(row.unitPrice).setScale(2, RoundingMode.HALF_UP)
        }
        val date = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale("es", "CU"))
            .format(java.util.Date(quote.updatedAt))
        val note = listOfNotNull(quote.notes.trim().ifBlank { null }, QUOTE_DISCLAIMER).joinToString("\n\n")
        return PdfData(
            documentTitle = "Cotización",
            subtitle = quote.title.trim().ifBlank { "Cotización de materiales e instalación" },
            clientLines = listOf(
                "Cliente" to quote.clientName,
                "CI" to quote.clientCi,
                "Teléfono" to quote.clientPhone,
                "Dirección" to quote.address,
                "Fecha" to date,
            ),
            rows = rows,
            total = total,
            totalLabel = "Total estimado:",
            closingNote = note,
        )
    }

    private fun buildDocument(data: PdfData): PdfDocument {
        val document = PdfDocument()

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(38, 38, 38)
            textSize = 21f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(90, 90, 90)
            textSize = 11.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(35, 35, 35)
            textSize = 10.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(55, 55, 55)
            textSize = 10.5f
        }
        val tableHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val tableTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(75, 75, 75)
            textSize = 9.2f
        }
        val totalLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(35, 35, 35)
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val totalValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(35, 35, 35)
            textSize = 14f
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(125, 125, 125)
            textSize = 9f
        }
        val notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(70, 70, 70)
            textSize = 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
        }
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(215, 215, 215)
            strokeWidth = 0.8f
        }
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(205, 205, 205)
            style = Paint.Style.STROKE
            strokeWidth = 0.7f
        }
        val headerBackgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(35, 35, 35)
            style = Paint.Style.FILL
        }

        var pageNumber = 1
        var page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
        var canvas = page.canvas
        var y = MARGIN

        fun finishAndStartPage() {
            document.finishPage(page)
            pageNumber += 1
            page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())
            canvas = page.canvas
            y = MARGIN
        }

        fun drawHeader() {
            canvas.drawText(data.documentTitle, MARGIN, y + 18f, titlePaint)
            y += 34f
            canvas.drawText(ellipsize(data.subtitle, subtitlePaint, PAGE_WIDTH - 2 * MARGIN), MARGIN, y, subtitlePaint)
            y += 18f
            canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, dividerPaint)
            y += 24f
        }

        fun drawClientLine(label: String, value: String?) {
            val clean = value?.trim().orEmpty().ifBlank { "—" }
            canvas.drawText("$label:", MARGIN, y, labelPaint)
            canvas.drawText(clean, 152f, y, valuePaint)
            y += 18f
        }

        fun drawTableHeader() {
            canvas.drawRect(TABLE_X_1, y, TABLE_RIGHT, y + TABLE_HEADER_HEIGHT, headerBackgroundPaint)
            val textY = y + 16f
            canvas.drawText("Material / Descripción", TABLE_X_1 + 6f, textY, tableHeaderPaint)
            canvas.drawText("Cantidad", TABLE_X_2 + 6f, textY, tableHeaderPaint)
            canvas.drawText("Unidad", TABLE_X_3 + 6f, textY, tableHeaderPaint)
            canvas.drawText("Precio unit.", TABLE_X_4 + 6f, textY, tableHeaderPaint)
            canvas.drawText("Subtotal", TABLE_X_5 + 6f, textY, tableHeaderPaint)
            y += TABLE_HEADER_HEIGHT
        }

        fun drawTableRow(name: String, unit: String, quantity: BigDecimal, unitPrice: BigDecimal, subtotal: BigDecimal) {
            if (y + TABLE_ROW_HEIGHT > PAGE_HEIGHT - 70f) {
                finishAndStartPage()
                drawHeader()
                drawTableHeader()
            }

            canvas.drawRect(TABLE_X_1, y, TABLE_RIGHT, y + TABLE_ROW_HEIGHT, gridPaint)
            canvas.drawLine(TABLE_X_2, y, TABLE_X_2, y + TABLE_ROW_HEIGHT, gridPaint)
            canvas.drawLine(TABLE_X_3, y, TABLE_X_3, y + TABLE_ROW_HEIGHT, gridPaint)
            canvas.drawLine(TABLE_X_4, y, TABLE_X_4, y + TABLE_ROW_HEIGHT, gridPaint)
            canvas.drawLine(TABLE_X_5, y, TABLE_X_5, y + TABLE_ROW_HEIGHT, gridPaint)

            val textY = y + 15f
            canvas.drawText(ellipsize(name, tableTextPaint, TABLE_X_2 - TABLE_X_1 - 12f), TABLE_X_1 + 6f, textY, tableTextPaint)
            canvas.drawText(formatQuantity(quantity), TABLE_X_2 + 6f, textY, tableTextPaint)
            canvas.drawText(ellipsize(unit.ifBlank { "—" }, tableTextPaint, TABLE_X_4 - TABLE_X_3 - 12f), TABLE_X_3 + 6f, textY, tableTextPaint)
            canvas.drawText("$" + formatMoney(unitPrice), TABLE_X_4 + 6f, textY, tableTextPaint)
            canvas.drawText("$" + formatMoney(subtotal), TABLE_X_5 + 6f, textY, tableTextPaint)
            y += TABLE_ROW_HEIGHT
        }

        drawHeader()
        data.clientLines.forEach { (label, value) -> drawClientLine(label, value) }
        y += 14f

        drawTableHeader()

        data.rows.forEach { row ->
            val subtotal = row.quantity.multiply(row.unitPrice).setScale(2, RoundingMode.HALF_UP)
            drawTableRow(row.name, row.unit, row.quantity, row.unitPrice, subtotal)
        }

        if (y + 72f > PAGE_HEIGHT - MARGIN) {
            finishAndStartPage()
            drawHeader()
        }

        y += 24f
        canvas.drawText(data.totalLabel, MARGIN, y, totalLabelPaint)
        canvas.drawText("$" + formatMoney(data.total), PAGE_WIDTH - 105f, y, totalValuePaint)

        data.closingNote?.let { note ->
            val lines = note.split("\n").flatMap { paragraph ->
                if (paragraph.isBlank()) listOf("") else wrapText(paragraph, notePaint, PAGE_WIDTH - 2 * MARGIN)
            }
            y += 30f
            lines.forEach { line ->
                if (y + NOTE_LINE_HEIGHT > PAGE_HEIGHT - 50f) {
                    finishAndStartPage()
                    drawHeader()
                }
                if (line.isNotEmpty()) canvas.drawText(line, MARGIN, y, notePaint)
                y += NOTE_LINE_HEIGHT
            }
        }

        canvas.drawText("Gracias por su confianza.", MARGIN, PAGE_HEIGHT - 34f, footerPaint)

        document.finishPage(page)
        return document
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val lines = mutableListOf<String>()
        var current = ""
        text.split(Regex("\\s+")).filter { it.isNotEmpty() }.forEach { word ->
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current = candidate
            } else {
                if (current.isNotEmpty()) lines += current
                current = if (paint.measureText(word) <= maxWidth) word else ellipsize(word, paint, maxWidth)
            }
        }
        if (current.isNotEmpty()) lines += current
        return lines
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        val suffix = "…"
        var candidate = text
        while (candidate.isNotEmpty() && paint.measureText(candidate + suffix) > maxWidth) {
            candidate = candidate.dropLast(1)
        }
        return candidate + suffix
    }

    private fun parseCustom(value: String): Pair<String, String> {
        val parts = value.split(CUSTOM_UNIT_SEPARATOR, limit = 2)
        return if (parts.size == 2) parts[0] to parts[1] else value to ""
    }

    private fun formatMoney(value: BigDecimal): String =
        value.setScale(2, RoundingMode.HALF_UP).toPlainString()

    private fun formatQuantity(value: BigDecimal): String =
        value.setScale(2, RoundingMode.HALF_UP).toPlainString()
}
