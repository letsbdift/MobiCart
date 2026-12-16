package com.mobicart.util

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.mobicart.data.model.Branch
import com.mobicart.data.model.PhoneDevice
import com.mobicart.data.model.ShopConfig
import com.mobicart.data.model.Transaction
import java.io.File
import java.io.FileOutputStream
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Formatters {
    private val inrLocale = Locale("en", "IN")
    private val currencyFormat = NumberFormat.getCurrencyInstance(inrLocale).apply {
        maximumFractionDigits = 0
    }
    private val dateFormat = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
    private val dateTimeFormat = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())

    fun currency(amount: Double, symbol: String = "₹"): String {
        val formatted = currencyFormat.format(amount)
        return if (symbol == "₹") formatted else formatted.replace("₹", symbol)
    }

    fun date(millis: Long): String = if (millis <= 0L) "-" else dateFormat.format(Date(millis))
    fun dateTime(millis: Long): String = if (millis <= 0L) "-" else dateTimeFormat.format(Date(millis))

    fun maskImei(imei: String): String {
        return if (imei.length >= 10) "${imei.take(4)}••••${imei.takeLast(4)}" else imei
    }
}

object DocumentExporter {

    private fun getReportFile(context: Context, fileName: String): File {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        return File(dir, fileName)
    }

    private fun uriForFile(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    fun shareUri(context: Context, uri: Uri, mimeType: String, title: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun shareText(context: Context, text: String, title: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            putExtra(Intent.EXTRA_SUBJECT, title)
        }
        val chooser = Intent.createChooser(intent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun exportSaleInvoicePdf(
        context: Context,
        txn: Transaction,
        device: PhoneDevice?,
        shop: ShopConfig,
        branch: Branch?
    ): Result<Uri> {
        return try {
            val doc = PdfDocument()
            val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
            val page = doc.startPage(pageInfo)
            val c = page.canvas

            val headerPaint = Paint().apply {
                color = Color.rgb(30, 58, 138)
                textSize = 20f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val titlePaint = Paint().apply {
                color = Color.BLACK
                textSize = 14f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = Paint().apply {
                color = Color.DKGRAY
                textSize = 11f
            }
            val linePaint = Paint().apply {
                color = Color.LTGRAY
                strokeWidth = 1f
            }

            var y = 48f
            c.drawText(shop.shopName, 40f, y, headerPaint)
            y += 18f
            c.drawText("Branch: ${branch?.name ?: txn.branchId} (${branch?.code ?: ""})", 40f, y, bodyPaint)
            y += 15f
            c.drawText("GSTIN: ${branch?.gstin?.ifBlank { shop.gstin } ?: shop.gstin} | Ph: ${branch?.phone?.ifBlank { shop.phone } ?: shop.phone}", 40f, y, bodyPaint)
            y += 15f
            c.drawText(branch?.address?.ifBlank { shop.address } ?: shop.address, 40f, y, bodyPaint)
            y += 18f
            c.drawLine(40f, y, 555f, y, linePaint)
            y += 24f

            c.drawText("RETAIL TAX INVOICE", 40f, y, titlePaint)
            c.drawText("Invoice #: ${txn.invoiceNumber}", 360f, y, titlePaint)
            y += 18f
            c.drawText("Date: ${Formatters.dateTime(txn.timestamp)}", 40f, y, bodyPaint)
            c.drawText("Payment: ${txn.paymentMode} (${txn.paymentStatus})", 360f, y, bodyPaint)
            y += 24f

            c.drawText("Bill To:", 40f, y, titlePaint)
            y += 16f
            c.drawText("Customer: ${txn.partyName}", 40f, y, bodyPaint)
            y += 15f
            c.drawText("Phone: ${txn.partyPhone}", 40f, y, bodyPaint)
            y += 22f
            c.drawLine(40f, y, 555f, y, linePaint)
            y += 22f

            c.drawText("Item Details", 40f, y, titlePaint)
            c.drawText("Amount", 460f, y, titlePaint)
            y += 18f
            c.drawText(txn.itemTitle, 40f, y, bodyPaint)
            c.drawText(Formatters.currency(txn.amount + txn.discount), 460f, y, bodyPaint)
            y += 16f
            c.drawText("IMEI: ${txn.imei}", 40f, y, bodyPaint)
            if (device != null) {
                y += 15f
                c.drawText("Specs: ${device.ram} / ${device.storage} / ${device.color} (${device.grade})", 40f, y, bodyPaint)
            }
            y += 18f
            if (txn.discount > 0) {
                c.drawText("Discount", 40f, y, bodyPaint)
                c.drawText("- ${Formatters.currency(txn.discount)}", 460f, y, bodyPaint)
                y += 18f
            }
            c.drawLine(40f, y, 555f, y, linePaint)
            y += 22f

            c.drawText("Net Payable", 40f, y, titlePaint)
            c.drawText(Formatters.currency(txn.amount), 460f, y, titlePaint)
            y += 18f
            c.drawText("Paid Amount", 40f, y, bodyPaint)
            c.drawText(Formatters.currency(txn.paidAmount), 460f, y, bodyPaint)
            y += 16f
            if (txn.dueAmount > 0) {
                c.drawText("Balance Due", 40f, y, titlePaint)
                c.drawText(Formatters.currency(txn.dueAmount), 460f, y, titlePaint)
                y += 18f
            }

            y = 760f
            c.drawLine(40f, y, 555f, y, linePaint)
            y += 18f
            c.drawText(shop.invoiceFooter, 40f, y, bodyPaint)

            doc.finishPage(page)
            val file = getReportFile(context, "Invoice_${txn.invoiceNumber.replace("/", "_")}.pdf")
            FileOutputStream(file).use { doc.writeTo(it) }
            doc.close()
            Result.success(uriForFile(context, file))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun exportReadyStockCatalogPdf(
        context: Context,
        devices: List<PhoneDevice>,
        shop: ShopConfig,
        includeBuyingPrice: Boolean
    ): Result<Uri> {
        return exportLinesPdf(
            context = context,
            fileName = "MobiCart_ReadyStock_${System.currentTimeMillis()}.pdf",
            title = "${shop.shopName} — Ready to Sell Stock (${devices.size} Units)",
            subtitle = "Generated ${Formatters.dateTime(System.currentTimeMillis())}",
            lines = devices.mapIndexed { idx, d ->
                val pricePart = "Sell: ${Formatters.currency(d.targetSellPrice)}" +
                    if (includeBuyingPrice) " | Cost: ${Formatters.currency(d.totalCost())}" else ""
                "${idx + 1}. ${d.brand} ${d.model} (${d.ram}/${d.storage}, ${d.color}) | ${d.grade} | IMEI ${d.imei.takeLast(6)} | $pricePart"
            }
        )
    }

    fun exportLinesPdf(
        context: Context,
        fileName: String,
        title: String,
        subtitle: String,
        lines: List<String>
    ): Result<Uri> {
        return try {
            val doc = PdfDocument()
            val headerPaint = Paint().apply {
                color = Color.rgb(30, 58, 138)
                textSize = 16f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val subPaint = Paint().apply {
                color = Color.GRAY
                textSize = 10f
            }
            val rowPaint = Paint().apply {
                color = Color.BLACK
                textSize = 10f
            }

            var pageNum = 1
            var page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNum).create())
            var canvas = page.canvas
            canvas.drawText(title, 36f, 44f, headerPaint)
            canvas.drawText(subtitle, 36f, 60f, subPaint)
            var y = 86f

            for (line in lines) {
                if (y > 800f) {
                    doc.finishPage(page)
                    pageNum++
                    page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNum).create())
                    canvas = page.canvas
                    y = 48f
                }
                canvas.drawText(line.take(96), 36f, y, rowPaint)
                y += 16f
            }
            doc.finishPage(page)

            val file = getReportFile(context, fileName)
            FileOutputStream(file).use { doc.writeTo(it) }
            doc.close()
            Result.success(uriForFile(context, file))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun exportTransactionsCsv(
        context: Context,
        transactions: List<Transaction>,
        includeCostAndProfit: Boolean
    ): Result<Uri> {
        return try {
            val sb = StringBuilder()
            if (includeCostAndProfit) {
                sb.appendLine("Invoice,Date,Branch,Type,Item,IMEI,Party,Phone,Amount,CostBasis,Profit,Paid,Due,Mode,Status")
            } else {
                sb.appendLine("Invoice,Date,Branch,Type,Item,IMEI,Party,Phone,Amount,Paid,Due,Mode,Status")
            }
            for (t in transactions) {
                val base = listOf(
                    t.invoiceNumber,
                    Formatters.dateTime(t.timestamp),
                    t.branchId,
                    t.type,
                    t.itemTitle,
                    t.imei,
                    t.partyName,
                    t.partyPhone,
                    t.amount.toString()
                )
                val tail = listOf(
                    t.paidAmount.toString(),
                    t.dueAmount.toString(),
                    t.paymentMode,
                    t.paymentStatus
                )
                val row = if (includeCostAndProfit) {
                    base + listOf(t.costBasis.toString(), t.profit.toString()) + tail
                } else {
                    base + tail
                }
                sb.appendLine(row.joinToString(",") { "\"${it.replace("\"", "\"\"")}\"" })
            }
            val file = getReportFile(context, "MobiCart_Report_${System.currentTimeMillis()}.csv")
            file.writeText(sb.toString())
            Result.success(uriForFile(context, file))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun buildReadyStockWhatsAppText(
        devices: List<PhoneDevice>,
        shop: ShopConfig,
        includeBuyingPrice: Boolean
    ): String {
        val sb = StringBuilder()
        sb.appendLine("*${shop.shopName} — Ready Stock List (${devices.size} Units)*")
        sb.appendLine("Contact: ${shop.phone}")
        sb.appendLine("--------------------------------")
        devices.forEachIndexed { i, d ->
            val boxTag = if (d.hasBox) " | With Box" else ""
            val costTag = if (includeBuyingPrice) " (Cost: ${Formatters.currency(d.totalCost())})" else ""
            sb.appendLine("${i + 1}. *${d.brand} ${d.model}* (${d.ram}/${d.storage}, ${d.color})")
            sb.appendLine("   ${d.grade}$boxTag | Price: *${Formatters.currency(d.targetSellPrice)}*$costTag")
        }
        return sb.toString()
    }
}
