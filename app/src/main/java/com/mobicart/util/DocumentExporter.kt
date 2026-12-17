package com.mobicart.util

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.mobicart.data.model.*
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

    /**
     * Launches Android system PrintManager for Thermal 80mm or A4 PDF printing.
     */
    fun printPdfUri(context: Context, pdfUri: Uri, jobName: String) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(jobName)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                try {
                    context.contentResolver.openInputStream(pdfUri)?.use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                }
            }
        }
        printManager.print(jobName, adapter, null)
    }

    /**
     * Generates simple & professional Retail Invoice in A4 (595x842) or Thermal 80mm (226x640) format.
     */
    fun exportSaleInvoicePdf(
        context: Context,
        txn: Transaction,
        device: PhoneDevice?,
        shop: ShopConfig,
        branch: Branch?,
        isThermal80mm: Boolean = false
    ): Result<Uri> {
        return try {
            val doc = PdfDocument()
            val gst = txn.gstNumber.ifBlank { branch?.gstin?.ifBlank { shop.gstin } ?: shop.gstin }
            val modelName = device?.let { "${it.brand} ${it.model}".trim() } ?: txn.itemTitle
            val storage = device?.storage ?: "-"
            val ram = device?.ram ?: "-"
            val warranty = if (txn.warrantyDays > 0) txn.warrantyDays else shop.defaultWarrantyDays

            if (isThermal80mm) {
                val pageInfo = PdfDocument.PageInfo.Builder(226, 620, 1).create()
                val page = doc.startPage(pageInfo)
                val c = page.canvas
                val hPaint = Paint().apply { color = Color.BLACK; textSize = 11f; typeface = Typeface.DEFAULT_BOLD }
                val bPaint = Paint().apply { color = Color.BLACK; textSize = 8.5f }
                val lineP = Paint().apply { color = Color.GRAY; strokeWidth = 0.8f }
                var y = 20f
                c.drawText(shop.shopName.take(28), 10f, y, hPaint); y += 13f
                c.drawText(branch?.name ?: "Main Branch", 10f, y, bPaint); y += 11f
                if (gst.isNotBlank()) { c.drawText("GSTIN: $gst", 10f, y, bPaint); y += 11f }
                c.drawText("Ph: ${shop.phone}", 10f, y, bPaint); y += 12f
                c.drawLine(10f, y, 216f, y, lineP); y += 14f

                c.drawText("INV: ${txn.invoiceNumber}", 10f, y, hPaint); y += 12f
                c.drawText("Date: ${Formatters.dateTime(txn.timestamp)}", 10f, y, bPaint); y += 14f
                c.drawText("Customer: ${txn.partyName}", 10f, y, bPaint); y += 12f
                c.drawText("Mobile: ${txn.partyPhone}", 10f, y, bPaint); y += 14f
                c.drawLine(10f, y, 216f, y, lineP); y += 14f

                c.drawText("Model: $modelName", 10f, y, hPaint); y += 12f
                c.drawText("RAM/Storage: $ram / $storage", 10f, y, bPaint); y += 12f
                c.drawText("IMEI: ${txn.imei}", 10f, y, bPaint); y += 14f
                c.drawLine(10f, y, 216f, y, lineP); y += 14f

                c.drawText("Selling Price: ${Formatters.currency(txn.amount + txn.discount)}", 10f, y, bPaint); y += 12f
                if (txn.discount > 0) { c.drawText("Discount: -${Formatters.currency(txn.discount)}", 10f, y, bPaint); y += 12f }
                c.drawText("Net Total: ${Formatters.currency(txn.amount)}", 10f, y, hPaint); y += 13f
                c.drawText("Mode: ${txn.paymentMode}", 10f, y, bPaint); y += 12f
                if (txn.cashAmount > 0 || txn.upiAmount > 0) {
                    c.drawText("Cash: ${Formatters.currency(txn.cashAmount)} | UPI: ${Formatters.currency(txn.upiAmount)}", 10f, y, bPaint); y += 12f
                }
                if (txn.dueAmount > 0) { c.drawText("Balance Due: ${Formatters.currency(txn.dueAmount)}", 10f, y, hPaint); y += 12f }
                y += 6f
                c.drawText("Warranty: $warranty Days", 10f, y, hPaint); y += 14f
                c.drawLine(10f, y, 216f, y, lineP); y += 14f
                drawWrappedText(c, shop.invoiceFooter, 10f, y, 206, 7.5f, Color.DKGRAY)
                doc.finishPage(page)
            } else {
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
                    textSize = 13f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                val bodyPaint = Paint().apply {
                    color = Color.DKGRAY
                    textSize = 11f
                }
                val linePaint = Paint().apply { color = Color.LTGRAY; strokeWidth = 1f }

                var y = 48f
                c.drawText(shop.shopName, 40f, y, headerPaint); y += 18f
                c.drawText("Branch: ${branch?.name ?: txn.branchId} | Ph: ${branch?.phone?.ifBlank { shop.phone } ?: shop.phone}", 40f, y, bodyPaint); y += 15f
                if (gst.isNotBlank()) { c.drawText("GSTIN: $gst", 40f, y, bodyPaint); y += 15f }
                c.drawText(branch?.address?.ifBlank { shop.address } ?: shop.address, 40f, y, bodyPaint); y += 18f
                c.drawLine(40f, y, 555f, y, linePaint); y += 24f

                c.drawText("MOBILE RETAIL INVOICE", 40f, y, titlePaint)
                c.drawText("Invoice #: ${txn.invoiceNumber}", 360f, y, titlePaint); y += 18f
                c.drawText("Date: ${Formatters.dateTime(txn.timestamp)}", 40f, y, bodyPaint)
                c.drawText("Warranty: $warranty Days", 360f, y, bodyPaint); y += 24f

                c.drawText("Customer Name: ${txn.partyName}", 40f, y, titlePaint); y += 16f
                c.drawText("Mobile Number: ${txn.partyPhone}", 40f, y, bodyPaint); y += 22f
                c.drawLine(40f, y, 555f, y, linePaint); y += 22f

                // Clean column-wise item block
                c.drawText("Model Name", 40f, y, titlePaint)
                c.drawText("RAM / Storage", 220f, y, titlePaint)
                c.drawText("IMEI Number", 335f, y, titlePaint)
                c.drawText("Price", 490f, y, titlePaint)
                y += 18f

                c.drawText(modelName.take(26), 40f, y, bodyPaint)
                c.drawText("$ram / $storage", 220f, y, bodyPaint)
                c.drawText(txn.imei, 335f, y, bodyPaint)
                c.drawText(Formatters.currency(txn.amount + txn.discount), 490f, y, bodyPaint)
                y += 22f

                if (txn.discount > 0) {
                    c.drawText("Discount", 360f, y, bodyPaint)
                    c.drawText("- ${Formatters.currency(txn.discount)}", 490f, y, bodyPaint)
                    y += 18f
                }
                c.drawLine(40f, y, 555f, y, linePaint); y += 22f

                c.drawText("Selling Price (Net)", 40f, y, titlePaint)
                c.drawText(Formatters.currency(txn.amount), 490f, y, titlePaint); y += 18f
                c.drawText("Payment Mode: ${txn.paymentMode} (${txn.paymentStatus})", 40f, y, bodyPaint)
                c.drawText("Paid: ${Formatters.currency(txn.paidAmount)}", 490f, y, bodyPaint); y += 16f
                if (txn.cashAmount > 0 || txn.upiAmount > 0) {
                    c.drawText("Split Breakdown — Cash: ${Formatters.currency(txn.cashAmount)} | UPI: ${Formatters.currency(txn.upiAmount)}", 40f, y, bodyPaint); y += 16f
                }
                if (txn.dueAmount > 0) {
                    c.drawText("Balance Due: ${Formatters.currency(txn.dueAmount)}", 40f, y, titlePaint); y += 18f
                }

                y = 740f
                c.drawLine(40f, y, 555f, y, linePaint); y += 18f
                drawWrappedText(c, shop.invoiceFooter, 40f, y, 515, 10f, Color.DKGRAY)
                doc.finishPage(page)
            }

            val suffix = if (isThermal80mm) "80mm" else "A4"
            val file = getReportFile(context, "Invoice_${txn.invoiceNumber.replace("/", "_")}_$suffix.pdf")
            FileOutputStream(file).use { doc.writeTo(it) }
            doc.close()
            Result.success(uriForFile(context, file))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Generates a clean, column-wise Ready-to-Sell PDF Stock List with exact columns:
     * IMEI Number | Model Name | Storage | RAM | Selling Price
     */
    fun exportReadyStockTablePdf(
        context: Context,
        devices: List<PhoneDevice>,
        shop: ShopConfig
    ): Result<Uri> {
        return try {
            val doc = PdfDocument()
            val titlePaint = Paint().apply {
                color = Color.rgb(30, 58, 138)
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
            }
            val subPaint = Paint().apply { color = Color.GRAY; textSize = 9.5f }
            val headerBgPaint = Paint().apply { color = Color.rgb(30, 58, 138) }
            val headerTextPaint = Paint().apply { color = Color.WHITE; textSize = 9.5f; typeface = Typeface.DEFAULT_BOLD }
            val rowPaint = Paint().apply { color = Color.BLACK; textSize = 9.2f }
            val gridPaint = Paint().apply { color = Color.rgb(226, 232, 240); strokeWidth = 0.8f }

            val colX = floatArrayOf(34f, 152f, 340f, 415f, 482f)
            var pageNum = 1
            var page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNum).create())
            var c = page.canvas

            fun drawHeader(canvas: android.graphics.Canvas): Float {
                canvas.drawText("${shop.shopName} — Ready to Sell Stock (${devices.size})", 34f, 38f, titlePaint)
                canvas.drawText("Generated: ${Formatters.dateTime(System.currentTimeMillis())} | Ph: ${shop.phone}", 34f, 54f, subPaint)
                canvas.drawRect(30f, 64f, 565f, 84f, headerBgPaint)
                canvas.drawText("IMEI Number", colX[0], 77f, headerTextPaint)
                canvas.drawText("Model Name", colX[1], 77f, headerTextPaint)
                canvas.drawText("Storage", colX[2], 77f, headerTextPaint)
                canvas.drawText("RAM", colX[3], 77f, headerTextPaint)
                canvas.drawText("Selling Price", colX[4], 77f, headerTextPaint)
                return 100f
            }

            var y = drawHeader(c)
            devices.forEach { d ->
                if (y > 805f) {
                    doc.finishPage(page)
                    pageNum++
                    page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNum).create())
                    c = page.canvas
                    y = drawHeader(c)
                }
                c.drawText(d.imei.take(16), colX[0], y, rowPaint)
                c.drawText("${d.brand} ${d.model}".trim().take(28), colX[1], y, rowPaint)
                c.drawText(d.storage, colX[2], y, rowPaint)
                c.drawText(d.ram, colX[3], y, rowPaint)
                c.drawText(Formatters.currency(d.targetSellPrice), colX[4], y, rowPaint)
                c.drawLine(30f, y + 5f, 565f, y + 5f, gridPaint)
                y += 18f
            }
            doc.finishPage(page)

            val file = getReportFile(context, "MobiCart_ReadyStock_${System.currentTimeMillis()}.pdf")
            FileOutputStream(file).use { doc.writeTo(it) }
            doc.close()
            Result.success(uriForFile(context, file))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Generates Shapath Patra (Seller Declaration) PDF in Hindi, English, or Bilingual.
     */
    fun exportShapathPatraPdf(
        context: Context,
        device: PhoneDevice,
        shop: ShopConfig,
        language: String = ShapathLanguage.BILINGUAL
    ): Result<Uri> {
        return try {
            val doc = PdfDocument()
            val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
            val c = page.canvas
            val headerPaint = Paint().apply {
                color = Color.rgb(30, 58, 138)
                textSize = 17f
                typeface = Typeface.DEFAULT_BOLD
            }
            val subPaint = Paint().apply { color = Color.DKGRAY; textSize = 11f }

            var y = 44f
            c.drawText("SHAPATH PATRA / शपथ पत्र (SELLER DECLARATION)", 40f, y, headerPaint); y += 20f
            c.drawText("${shop.shopName} | Ph: ${shop.phone}", 40f, y, subPaint); y += 16f
            c.drawText("Date: ${Formatters.dateTime(device.purchasedAt)}", 40f, y, subPaint); y += 24f

            val details = """
Seller Name (विक्रेता का नाम): ${device.customerName}
Mobile Number (मोबाइल नंबर): ${device.customerPhone}
Address (पता): ${device.customerAddress.ifBlank { "N/A" }}
ID Proof (${device.kycDocType}): ${device.kycDocNumber.ifBlank { "Verified" }}

Device Details (मोबाइल विवरण):
Brand & Model: ${device.brand} ${device.model} (${device.ram} / ${device.storage}, ${device.color})
IMEI Number: ${device.imei}
Purchase Amount (खरीद मूल्य): ${Formatters.currency(device.buyPrice)} (${device.paymentMode})
            """.trimIndent()
            y += drawWrappedText(c, details, 40f, y, 515, 11f, Color.BLACK) + 18f

            val englishDecl = """
DECLARATION (ENGLISH):
I, ${device.customerName}, hereby declare that the above mobile phone bearing IMEI ${device.imei} is my bonafide personal property, is not stolen, lost, financed under any active EMI/lock, or involved in any illegal activity. I am selling it voluntarily to ${shop.shopName} with full ownership rights and valid KYC. I accept full legal responsibility if any ownership dispute arises in the future.
            """.trimIndent()

            val hindiDecl = """
शपथ पत्र / घोषणा (हिंदी):
मैं, ${device.customerName}, एतद्द्वारा सत्यनिष्ठा से घोषणा करता/करती हूँ कि उपरोक्त मोबाइल फोन (IMEI: ${device.imei}) मेरी वैध व्यक्तिगत संपत्ति है। यह फोन चोरी का नहीं है, किसी ईएमआई/फाइनेंस या कानूनी विवाद में नहीं है। मैं इसे स्वेच्छा से अपने वैध केवाईसी दस्तावेज़ों के साथ ${shop.shopName} को बेच रहा/रही हूँ। भविष्य में किसी भी स्वामित्व विवाद की पूर्ण कानूनी जिम्मेदारी मेरी होगी।
            """.trimIndent()

            val bodyText = when (language) {
                ShapathLanguage.ENGLISH -> englishDecl
                ShapathLanguage.HINDI -> hindiDecl
                else -> "$hindiDecl\n\n$englishDecl"
            }
            y += drawWrappedText(c, bodyText, 40f, y, 515, 11f, Color.DKGRAY) + 48f

            c.drawText("Seller Signature (विक्रेता हस्ताक्षर): _______________________", 40f, y.coerceAtMost(760f), subPaint)
            c.drawText("Authorized Store Sign: ___________________", 340f, y.coerceAtMost(760f), subPaint)

            doc.finishPage(page)
            val file = getReportFile(context, "ShapathPatra_${device.imei.takeLast(6)}_${System.currentTimeMillis()}.pdf")
            FileOutputStream(file).use { doc.writeTo(it) }
            doc.close()
            Result.success(uriForFile(context, file))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun exportKycRegisterPdf(context: Context, devices: List<PhoneDevice>, shop: ShopConfig): Result<Uri> {
        val kycList = devices.filter { it.sourceType == "Customer" }
        return exportLinesPdf(
            context = context,
            fileName = "MobiCart_KYC_Register_${System.currentTimeMillis()}.pdf",
            title = "${shop.shopName} — Customer KYC Register (${kycList.size})",
            subtitle = "Generated ${Formatters.dateTime(System.currentTimeMillis())}",
            lines = kycList.mapIndexed { idx, d ->
                "${idx + 1}. ${d.customerName} (${d.customerPhone}) | ${d.kycDocType}: ${d.kycDocNumber.ifBlank { "-" }} | ${d.brand} ${d.model} | IMEI ${d.imei} | ${if (d.kycComplete) "Verified" else "Pending"}"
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
            val subPaint = Paint().apply { color = Color.GRAY; textSize = 10f }
            val rowPaint = Paint().apply { color = Color.BLACK; textSize = 9.5f }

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
                sb.appendLine("Invoice,Date,Branch,Type,Item,IMEI,Party,Phone,Amount,CostBasis,Profit,Paid,Cash,UPI,Due,Mode,Status")
            } else {
                sb.appendLine("Invoice,Date,Branch,Type,Item,IMEI,Party,Phone,Amount,Paid,Due,Mode,Status")
            }
            for (t in transactions) {
                val base = listOf(
                    t.invoiceNumber, Formatters.dateTime(t.timestamp), t.branchId, t.type,
                    t.itemTitle, t.imei, t.partyName, t.partyPhone, t.amount.toString()
                )
                val tail = listOf(t.paidAmount.toString(), t.dueAmount.toString(), t.paymentMode, t.paymentStatus)
                val row = if (includeCostAndProfit) {
                    base + listOf(t.costBasis.toString(), t.profit.toString(), t.paidAmount.toString(), t.cashAmount.toString(), t.upiAmount.toString(), t.dueAmount.toString(), t.paymentMode, t.paymentStatus)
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

    fun buildSaleBillWhatsAppText(txn: Transaction, device: PhoneDevice?, shop: ShopConfig): String {
        val model = device?.let { "${it.brand} ${it.model}".trim() } ?: txn.itemTitle
        val ramStorage = device?.let { "${it.ram} / ${it.storage}" } ?: "-"
        val warranty = if (txn.warrantyDays > 0) txn.warrantyDays else shop.defaultWarrantyDays
        return buildString {
            appendLine("*${shop.shopName} — Tax Invoice*")
            if (shop.gstin.isNotBlank()) appendLine("GSTIN: ${shop.gstin}")
            appendLine("Invoice #: *${txn.invoiceNumber}* | Date: ${Formatters.dateTime(txn.timestamp)}")
            appendLine("Customer: ${txn.partyName} (${txn.partyPhone})")
            appendLine("--------------------------------")
            appendLine("*$model* ($ramStorage)")
            appendLine("IMEI: `${txn.imei}`")
            appendLine("Selling Price: *${Formatters.currency(txn.amount)}*")
            appendLine("Payment: ${txn.paymentMode} (${txn.paymentStatus})")
            if (txn.dueAmount > 0) appendLine("Balance Due: ${Formatters.currency(txn.dueAmount)}")
            appendLine("Warranty: *$warranty Days*")
            appendLine("--------------------------------")
            appendLine(shop.invoiceFooter)
        }
    }

    @Suppress("DEPRECATION")
    private fun drawWrappedText(
        canvas: android.graphics.Canvas,
        text: String,
        x: Float,
        y: Float,
        widthPx: Int,
        textSizeSp: Float,
        colorInt: Int
    ): Float {
        val tp = TextPaint().apply {
            color = colorInt
            textSize = textSizeSp
            isAntiAlias = true
        }
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, tp, widthPx)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .build()
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
        return layout.height.toFloat()
    }
}
