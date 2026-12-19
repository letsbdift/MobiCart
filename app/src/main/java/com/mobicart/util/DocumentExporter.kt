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
import com.mobicart.ui.viewmodel.BranchMetricRow
import com.mobicart.ui.viewmodel.DashboardMetrics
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

    private fun storeTitle(shop: ShopConfig, branch: Branch? = null): String {
        val raw = shop.shopName.trim()
        return if (raw.isNotBlank() && !raw.equals("MobiCart", ignoreCase = true)) {
            raw
        } else {
            branch?.name?.ifBlank { "My Mobile Store" } ?: "My Mobile Store"
        }
    }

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
     * Attempts to share a PDF + caption directly to WhatsApp for the chosen recipient phone,
     * falling back gracefully to WhatsApp Business or the Android system share sheet if needed.
     */
    fun sharePdfViaWhatsApp(
        context: Context,
        pdfUri: Uri,
        caption: String,
        recipientPhoneDigits: String
    ) {
        val digits = recipientPhoneDigits.filter { it.isDigit() }
        val packagesToTry = listOf("com.whatsapp", "com.whatsapp.w4b")
        for (pkg in packagesToTry) {
            val targeted = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                setPackage(pkg)
                putExtra(Intent.EXTRA_STREAM, pdfUri)
                putExtra(Intent.EXTRA_TEXT, caption)
                if (digits.length >= 10) {
                    putExtra("jid", "$digits@s.whatsapp.net")
                }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (targeted.resolveActivity(context.packageManager) != null) {
                runCatching {
                    context.startActivity(targeted)
                    return
                }
            }
        }
        // Graceful fallback to native share sheet
        val fallback = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, pdfUri)
            putExtra(Intent.EXTRA_TEXT, caption)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(fallback, "Share Stock PDF via WhatsApp").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }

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
     * Retail Invoice in A4 or Thermal 80mm Table format using Store Name (never AppName).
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
            val storeName = storeTitle(shop, branch)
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
                c.drawText(storeName.take(28), 10f, y, hPaint); y += 13f
                c.drawText(branch?.name ?: "Main Store", 10f, y, bPaint); y += 11f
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
                    textSize = 12f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                val bodyPaint = Paint().apply { color = Color.DKGRAY; textSize = 10.5f }
                val headerBg = Paint().apply { color = Color.rgb(30, 58, 138) }
                val headerTxt = Paint().apply { color = Color.WHITE; textSize = 10f; typeface = Typeface.DEFAULT_BOLD }
                val borderP = Paint().apply { color = Color.rgb(203, 213, 225); strokeWidth = 1f; style = Paint.Style.STROKE }

                var y = 46f
                c.drawText(storeName, 36f, y, headerPaint); y += 18f
                c.drawText("Branch: ${branch?.name ?: txn.branchId} | Ph: ${branch?.phone?.ifBlank { shop.phone } ?: shop.phone}", 36f, y, bodyPaint); y += 15f
                if (gst.isNotBlank()) { c.drawText("GSTIN: $gst", 36f, y, bodyPaint); y += 15f }
                c.drawText(branch?.address?.ifBlank { shop.address } ?: shop.address, 36f, y, bodyPaint); y += 22f

                // Invoice meta box
                c.drawRect(36f, y, 559f, y + 54f, borderP)
                c.drawText("RETAIL INVOICE", 46f, y + 18f, titlePaint)
                c.drawText("Invoice #: ${txn.invoiceNumber}", 360f, y + 18f, titlePaint)
                c.drawText("Customer: ${txn.partyName} (${txn.partyPhone})", 46f, y + 34f, bodyPaint)
                c.drawText("Date: ${Formatters.dateTime(txn.timestamp)}", 360f, y + 34f, bodyPaint)
                c.drawText("Warranty: $warranty Days", 46f, y + 48f, bodyPaint)
                c.drawText("Payment: ${txn.paymentMode} (${txn.paymentStatus})", 360f, y + 48f, bodyPaint)
                y += 74f

                // Item Table
                c.drawRect(36f, y, 559f, y + 22f, headerBg)
                c.drawText("Model Name", 44f, y + 15f, headerTxt)
                c.drawText("RAM / Storage", 215f, y + 15f, headerTxt)
                c.drawText("IMEI Number", 320f, y + 15f, headerTxt)
                c.drawText("Selling Price", 468f, y + 15f, headerTxt)
                y += 22f

                c.drawRect(36f, y, 559f, y + 26f, borderP)
                c.drawText(modelName.take(26), 44f, y + 17f, bodyPaint)
                c.drawText("$ram / $storage", 215f, y + 17f, bodyPaint)
                c.drawText(txn.imei, 320f, y + 17f, bodyPaint)
                c.drawText(Formatters.currency(txn.amount + txn.discount), 468f, y + 17f, bodyPaint)
                y += 40f

                // Summary Table
                val summaryRows = buildList {
                    if (txn.discount > 0) add("Discount" to "- ${Formatters.currency(txn.discount)}")
                    add("Net Payable Amount" to Formatters.currency(txn.amount))
                    add("Paid Amount" to Formatters.currency(txn.paidAmount))
                    if (txn.cashAmount > 0 || txn.upiAmount > 0) {
                        add("Split Payment (Cash / UPI)" to "${Formatters.currency(txn.cashAmount)} / ${Formatters.currency(txn.upiAmount)}")
                    }
                    if (txn.dueAmount > 0) add("Balance Due" to Formatters.currency(txn.dueAmount))
                }
                summaryRows.forEach { (k, v) ->
                    c.drawRect(300f, y, 559f, y + 22f, borderP)
                    c.drawText(k, 308f, y + 15f, if (k.startsWith("Net")) titlePaint else bodyPaint)
                    c.drawText(v, 468f, y + 15f, if (k.startsWith("Net")) titlePaint else bodyPaint)
                    y += 22f
                }

                y = 740f
                c.drawLine(36f, y, 559f, y, borderP); y += 18f
                drawWrappedText(c, shop.invoiceFooter, 36f, y, 523, 10f, Color.DKGRAY)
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
     * Column-wise Ready-to-Sell PDF Stock List:
     * IMEI Number | Model Name | Storage | RAM | Selling Price
     */
    fun exportReadyStockTablePdf(
        context: Context,
        devices: List<PhoneDevice>,
        shop: ShopConfig
    ): Result<Uri> {
        val headers = listOf("IMEI Number", "Model Name", "Storage", "RAM", "Selling Price")
        val colX = listOf(34f, 152f, 340f, 415f, 482f)
        val rows = devices.map { d ->
            listOf(
                d.imei.take(16),
                "${d.brand} ${d.model}".trim().take(28),
                d.storage,
                d.ram,
                Formatters.currency(d.targetSellPrice)
            )
        }
        return exportSingleTablePdf(
            context = context,
            fileName = "ReadyStock_${System.currentTimeMillis()}.pdf",
            title = "${storeTitle(shop)} — Ready to Sell Stock (${devices.size})",
            subtitle = "Generated: ${Formatters.dateTime(System.currentTimeMillis())} | Ph: ${shop.phone}",
            headers = headers,
            colX = colX,
            rows = rows
        )
    }

    /**
     * Single-Customer Privacy-Safe Quotation PDF:
     * Excludes purchase cost, dealer cost, repair expenses, profit margin, KYC photos, previous seller, and internal notes.
     */
    fun exportSingleCustomerQuotePdf(
        context: Context,
        device: PhoneDevice,
        quotedPrice: Double,
        shop: ShopConfig,
        branch: Branch? = null,
        includeHardwareBadge: Boolean = true,
        maskImei: Boolean = true
    ): Result<Uri> {
        return try {
            val doc = PdfDocument()
            val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
            val c = page.canvas

            val headerPaint = Paint().apply {
                color = Color.rgb(19, 78, 53)
                textSize = 20f
                typeface = Typeface.DEFAULT_BOLD
            }
            val subPaint = Paint().apply { color = Color.DKGRAY; textSize = 10.5f }
            val labelPaint = Paint().apply { color = Color.GRAY; textSize = 10f; typeface = Typeface.DEFAULT_BOLD }
            val valPaint = Paint().apply { color = Color.BLACK; textSize = 11.5f; typeface = Typeface.DEFAULT_BOLD }
            val pricePaint = Paint().apply { color = Color.rgb(19, 78, 53); textSize = 22f; typeface = Typeface.DEFAULT_BOLD }
            val borderP = Paint().apply { color = Color.rgb(203, 213, 225); strokeWidth = 1f; style = Paint.Style.STROKE }

            var y = 48f
            c.drawText(storeTitle(shop, branch), 36f, y, headerPaint); y += 18f
            c.drawText("CUSTOMER DEVICE QUOTATION • Valid Today", 36f, y, subPaint); y += 15f
            c.drawText("Store Ph: ${branch?.phone?.ifBlank { shop.phone } ?: shop.phone} | ${branch?.address?.ifBlank { shop.address } ?: shop.address}", 36f, y, subPaint); y += 22f

            c.drawRect(36f, y, 559f, y + 250f, borderP)
            var cy = y + 24f
            c.drawText("DEVICE", 48f, cy, labelPaint)
            c.drawText("${device.brand} ${device.model}".trim(), 190f, cy, valPaint); cy += 24f

            c.drawText("SPECS & COLOR", 48f, cy, labelPaint)
            c.drawText("${device.ram} / ${device.storage} • ${device.color}", 190f, cy, valPaint); cy += 24f

            c.drawText("CONDITION GRADE", 48f, cy, labelPaint)
            c.drawText(device.grade, 190f, cy, valPaint); cy += 24f

            val imeiDisp = if (maskImei) Formatters.maskImei(device.imei) else device.imei
            c.drawText("IMEI / SERIAL", 48f, cy, labelPaint)
            c.drawText(imeiDisp, 190f, cy, valPaint); cy += 24f

            val accList = buildList {
                if (device.hasBox) add("Original Box")
                if (device.hasCharger) add("Charger")
                if (device.hasBill) add("Bill")
            }.ifEmpty { listOf("Device Only") }.joinToString(", ")
            c.drawText("ACCESSORIES", 48f, cy, labelPaint)
            c.drawText(accList, 190f, cy, valPaint); cy += 24f

            if (includeHardwareBadge) {
                val diag = device.safeDiagnosticReport()
                c.drawText("QUALITY CHECK", 48f, cy, labelPaint)
                c.drawText("${diag.passedCount()}/13 Hardware Passed • Battery ${diag.batteryHealthPercent}%", 190f, cy, valPaint); cy += 24f
            }

            val ageDays = ((System.currentTimeMillis() - device.purchasedAt).coerceAtLeast(0L) / 86_400_000L).toInt()
            c.drawText("WARRANTY / AGE", 48f, cy, labelPaint)
            c.drawText("${device.warrantyDays.takeIf { it > 0 } ?: shop.defaultWarrantyDays} Days Store Warranty • Listed ${ageDays}d ago", 190f, cy, valPaint); cy += 28f

            c.drawText("QUOTED OFFER PRICE", 48f, cy, labelPaint)
            c.drawText(Formatters.currency(quotedPrice), 190f, cy, pricePaint)

            y += 280f
            drawWrappedText(
                c,
                "Terms: Device inspection available in-store before purchase. Prices subject to availability. ${shop.invoiceFooter}",
                36f,
                y,
                523,
                10f,
                Color.DKGRAY
            )

            doc.finishPage(page)
            val file = getReportFile(context, "Quote_${device.imei.takeLast(6)}_${System.currentTimeMillis()}.pdf")
            FileOutputStream(file).use { doc.writeTo(it) }
            doc.close()
            Result.success(uriForFile(context, file))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Bulk Dealer Distribution Stock Sheet PDF:
     * Includes IMEI Number, Model Name, Storage/RAM, Condition Grade, Wholesale Price,
     * Suggested Retail Price, Dealer Margin, Summary Totals, and Stock Terms.
     * Excludes KYC photos, previous seller details, and internal notes.
     */
    fun exportDealerBulkStockPdf(
        context: Context,
        devices: List<PhoneDevice>,
        shop: ShopConfig,
        branch: Branch? = null,
        shareDateMillis: Long = System.currentTimeMillis(),
        expiryDateMillis: Long = System.currentTimeMillis() + 7L * 86_400_000L
    ): Result<Uri> {
        return try {
            val doc = PdfDocument()
            val titleP = Paint().apply { color = Color.rgb(19, 78, 53); textSize = 15f; typeface = Typeface.DEFAULT_BOLD }
            val subP = Paint().apply { color = Color.DKGRAY; textSize = 9.2f }
            val hdrBg = Paint().apply { color = Color.rgb(15, 23, 42) }
            val hdrTxt = Paint().apply { color = Color.WHITE; textSize = 8.5f; typeface = Typeface.DEFAULT_BOLD }
            val rowTxt = Paint().apply { color = Color.BLACK; textSize = 8.3f }
            val boldTxt = Paint().apply { color = Color.BLACK; textSize = 9f; typeface = Typeface.DEFAULT_BOLD }
            val borderP = Paint().apply { color = Color.rgb(203, 213, 225); strokeWidth = 0.8f; style = Paint.Style.STROKE }

            val storeName = storeTitle(shop, branch)
            val branchPhone = branch?.phone?.ifBlank { shop.phone } ?: shop.phone
            val headers = listOf("IMEI Number", "Model Name", "RAM/Stor", "Grade", "Wholesale", "Retail", "Dealer Margin")
            val colX = listOf(32f, 122f, 245f, 305f, 355f, 425f, 495f)

            var pageNum = 1
            var page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNum).create())
            var c = page.canvas

            fun drawHdr(canvas: android.graphics.Canvas, topY: Float): Float {
                canvas.drawRect(30f, topY, 565f, topY + 20f, hdrBg)
                headers.forEachIndexed { idx, h -> canvas.drawText(h, colX[idx], topY + 14f, hdrTxt) }
                return topY + 20f
            }

            c.drawText("$storeName — Dealer Distribution Stock Sheet (${devices.size} Units)", 32f, 38f, titleP)
            c.drawText("Share Date: ${Formatters.date(shareDateMillis)} | Valid Until: ${Formatters.date(expiryDateMillis)} | Ph: $branchPhone", 32f, 54f, subP)
            var y = drawHdr(c, 68f)

            var totalWholesale = 0.0
            var totalRetail = 0.0

            devices.forEach { d ->
                if (y > 760f) {
                    doc.finishPage(page)
                    pageNum++
                    page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNum).create())
                    c = page.canvas
                    y = drawHdr(c, 36f)
                }
                val wholesale = when {
                    d.minSellingPrice > 0.0 -> d.minSellingPrice
                    else -> d.targetSellPrice
                }
                val retail = d.targetSellPrice.coerceAtLeast(wholesale)
                val margin = (retail - wholesale).coerceAtLeast(0.0)
                totalWholesale += wholesale
                totalRetail += retail

                val row = listOf(
                    d.imei.take(15),
                    "${d.brand} ${d.model}".trim().take(21),
                    "${d.ram}/${d.storage}".replace(" ", "").take(10),
                    d.grade.replace("Grade ", "Gr "),
                    Formatters.currency(wholesale),
                    Formatters.currency(retail),
                    Formatters.currency(margin)
                )
                c.drawRect(30f, y, 565f, y + 18f, borderP)
                row.forEachIndexed { idx, cell -> c.drawText(cell, colX[idx], y + 13f, rowTxt) }
                y += 18f
            }

            if (y > 710f) {
                doc.finishPage(page)
                pageNum++
                page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNum).create())
                c = page.canvas
                y = 40f
            } else {
                y += 14f
            }

            val totalMargin = (totalRetail - totalWholesale).coerceAtLeast(0.0)
            c.drawRect(30f, y, 565f, y + 26f, borderP)
            c.drawText("TOTALS (${devices.size} Units)", 36f, y + 17f, boldTxt)
            c.drawText("Wholesale: ${Formatters.currency(totalWholesale)}", 215f, y + 17f, boldTxt)
            c.drawText("Retail: ${Formatters.currency(totalRetail)}", 350f, y + 17f, boldTxt)
            c.drawText("Margin: ${Formatters.currency(totalMargin)}", 468f, y + 17f, boldTxt)
            y += 38f

            c.drawText("STOCK TERMS & DEALER NOTES", 32f, y, boldTxt); y += 14f
            val terms = buildString {
                appendLine("• Offer Valid: ${Formatters.date(shareDateMillis)} to ${Formatters.date(expiryDateMillis)} (Subject to prior sale).")
                appendLine("• Grading & Warranty: Units inspected per store A/B/C grade standards; ${shop.defaultWarrantyDays}-day testing warranty unless stated.")
                appendLine("• Payment & Dispatch: Full payment / approved dealer credit terms before dispatch. Holds valid 24 hours on confirmation.")
                append("• Contact: $storeName | $branchPhone | ${branch?.address?.ifBlank { shop.address } ?: shop.address}")
            }
            drawWrappedText(c, terms, 32f, y, 528, 8.8f, Color.DKGRAY)

            doc.finishPage(page)
            val file = getReportFile(context, "DealerStockSheet_${System.currentTimeMillis()}.pdf")
            FileOutputStream(file).use { doc.writeTo(it) }
            doc.close()
            Result.success(uriForFile(context, file))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Full P&L, Cash/UPI, Branch Comparison, and Inventory Valuation PDF in clean Table format.
     */
    fun exportPnLReportTablePdf(
        context: Context,
        shop: ShopConfig,
        scopeName: String,
        metrics: DashboardMetrics,
        branchRows: List<BranchMetricRow>,
        devices: List<PhoneDevice>
    ): Result<Uri> {
        return try {
            val doc = PdfDocument()
            val titleP = Paint().apply { color = Color.rgb(30, 58, 138); textSize = 15f; typeface = Typeface.DEFAULT_BOLD }
            val subP = Paint().apply { color = Color.GRAY; textSize = 9.5f }
            val secP = Paint().apply { color = Color.BLACK; textSize = 11.5f; typeface = Typeface.DEFAULT_BOLD }
            val hdrBg = Paint().apply { color = Color.rgb(30, 58, 138) }
            val hdrTxt = Paint().apply { color = Color.WHITE; textSize = 9.5f; typeface = Typeface.DEFAULT_BOLD }
            val rowTxt = Paint().apply { color = Color.BLACK; textSize = 9f }
            val borderP = Paint().apply { color = Color.rgb(203, 213, 225); strokeWidth = 0.8f; style = Paint.Style.STROKE }

            var pageNum = 1
            var page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNum).create())
            var c = page.canvas
            c.drawText("${storeTitle(shop)} — Profit & Stock Report", 32f, 38f, titleP)
            c.drawText("Scope: $scopeName | Generated: ${Formatters.dateTime(System.currentTimeMillis())}", 32f, 54f, subP)
            var y = 74f

            fun newPageIfNeeded(needed: Float) {
                if (y + needed > 805f) {
                    doc.finishPage(page)
                    pageNum++
                    page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNum).create())
                    c = page.canvas
                    y = 42f
                }
            }

            fun drawTableSection(secTitle: String, headers: List<String>, colX: List<Float>, rows: List<List<String>>) {
                newPageIfNeeded(60f)
                c.drawText(secTitle, 32f, y, secP); y += 8f
                c.drawRect(30f, y, 565f, y + 20f, hdrBg)
                headers.forEachIndexed { idx, h -> c.drawText(h, colX[idx], y + 14f, hdrTxt) }
                y += 20f

                rows.forEach { row ->
                    if (y > 802f) {
                        doc.finishPage(page)
                        pageNum++
                        page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNum).create())
                        c = page.canvas
                        y = 42f
                        c.drawRect(30f, y, 565f, y + 20f, hdrBg)
                        headers.forEachIndexed { idx, h -> c.drawText(h, colX[idx], y + 14f, hdrTxt) }
                        y += 20f
                    }
                    c.drawRect(30f, y, 565f, y + 18f, borderP)
                    row.forEachIndexed { idx, cell -> c.drawText(cell, colX[idx], y + 13f, rowTxt) }
                    y += 18f
                }
                y += 14f
            }

            drawTableSection(
                "1. Financial & Stock Summary",
                listOf("Metric", "Value", "Metric", "Value"),
                listOf(36f, 175f, 300f, 445f),
                listOf(
                    listOf("Today's Sales", Formatters.currency(metrics.todaySales), "Today's Profit", Formatters.currency(metrics.todayProfit)),
                    listOf("Monthly Sales", Formatters.currency(metrics.monthlySales), "Monthly Profit", Formatters.currency(metrics.monthlyProfit)),
                    listOf("Today Cash / UPI", "${Formatters.currency(metrics.todayCashCollection)} / ${Formatters.currency(metrics.todayUpiCollection)}", "Monthly Cash / UPI", "${Formatters.currency(metrics.monthlyCashCollection)} / ${Formatters.currency(metrics.monthlyUpiCollection)}"),
                    listOf("Remaining Stock", "${metrics.currentStockCount} Units", "Sold Stock", "${metrics.soldStockCount} Units"),
                    listOf("Under Repair", "${metrics.inRepairCount} Units", "Stock Valuation", Formatters.currency(metrics.stockValuation)),
                    listOf("Customer Dues", Formatters.currency(metrics.receivableDues), "Dealer Payables", Formatters.currency(metrics.payableDues))
                )
            )

            if (branchRows.isNotEmpty()) {
                drawTableSection(
                    "2. Branch Comparison",
                    listOf("Branch", "Active Stock", "Total Sales", "Total Profit"),
                    listOf(36f, 240f, 340f, 460f),
                    branchRows.map {
                        listOf(it.branchName.take(28), "${it.stockCount} Units", Formatters.currency(it.salesTotal), Formatters.currency(it.profitTotal))
                    }
                )
            }

            val activeDevs = devices.filter { it.status != DeviceStatus.SOLD }
            drawTableSection(
                "3. Inventory Valuation (${activeDevs.size} Active Units)",
                listOf("IMEI", "Model", "Status", "Grade", "Unit Cost", "Sell Price"),
                listOf(34f, 140f, 285f, 360f, 425f, 498f),
                activeDevs.map { d ->
                    listOf(
                        d.imei.take(15),
                        "${d.brand} ${d.model}".trim().take(22),
                        d.status,
                        d.grade,
                        Formatters.currency(d.totalCost()),
                        Formatters.currency(d.targetSellPrice)
                    )
                }
            )

            doc.finishPage(page)
            val file = getReportFile(context, "PnL_Report_${System.currentTimeMillis()}.pdf")
            FileOutputStream(file).use { doc.writeTo(it) }
            doc.close()
            Result.success(uriForFile(context, file))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * KYC Register PDF in clean Table format.
     */
    fun exportKycRegisterTablePdf(context: Context, devices: List<PhoneDevice>, shop: ShopConfig): Result<Uri> {
        val kycList = devices.filter { it.sourceType == "Customer" }
        return exportSingleTablePdf(
            context = context,
            fileName = "KYC_Register_${System.currentTimeMillis()}.pdf",
            title = "${storeTitle(shop)} — Customer KYC Register (${kycList.size})",
            subtitle = "Generated: ${Formatters.dateTime(System.currentTimeMillis())}",
            headers = listOf("Customer & Mobile", "ID Proof", "Model", "IMEI Number", "Status"),
            colX = listOf(34f, 175f, 285f, 390f, 505f),
            rows = kycList.map { d ->
                listOf(
                    "${d.customerName.take(16)} (${d.customerPhone.takeLast(10)})",
                    "${d.kycDocType}: ${d.kycDocNumber.take(12)}",
                    "${d.brand} ${d.model}".take(16),
                    d.imei.take(15),
                    if (d.kycComplete) "Verified" else "Pending"
                )
            }
        )
    }

    /**
     * Sales & Transactions Table PDF.
     */
    fun exportSalesHistoryTablePdf(context: Context, transactions: List<Transaction>, shop: ShopConfig): Result<Uri> {
        return exportSingleTablePdf(
            context = context,
            fileName = "Sales_Register_${System.currentTimeMillis()}.pdf",
            title = "${storeTitle(shop)} — Sales & Transaction Register (${transactions.size})",
            subtitle = "Generated: ${Formatters.dateTime(System.currentTimeMillis())}",
            headers = listOf("Invoice #", "Type", "Model / Item", "Party", "Amount", "Mode"),
            colX = listOf(34f, 125f, 205f, 335f, 435f, 505f),
            rows = transactions.map { t ->
                listOf(
                    t.invoiceNumber.take(14),
                    t.type.take(12),
                    t.itemTitle.take(20),
                    t.partyName.take(16),
                    Formatters.currency(t.amount),
                    t.paymentMode.take(9)
                )
            }
        )
    }

    private fun exportSingleTablePdf(
        context: Context,
        fileName: String,
        title: String,
        subtitle: String,
        headers: List<String>,
        colX: List<Float>,
        rows: List<List<String>>
    ): Result<Uri> {
        return try {
            val doc = PdfDocument()
            val titleP = Paint().apply { color = Color.rgb(30, 58, 138); textSize = 15f; typeface = Typeface.DEFAULT_BOLD }
            val subP = Paint().apply { color = Color.GRAY; textSize = 9.5f }
            val hdrBg = Paint().apply { color = Color.rgb(30, 58, 138) }
            val hdrTxt = Paint().apply { color = Color.WHITE; textSize = 9.2f; typeface = Typeface.DEFAULT_BOLD }
            val rowTxt = Paint().apply { color = Color.BLACK; textSize = 8.8f }
            val borderP = Paint().apply { color = Color.rgb(203, 213, 225); strokeWidth = 0.8f; style = Paint.Style.STROKE }

            var pageNum = 1
            var page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNum).create())
            var c = page.canvas

            fun drawHeader(canvas: android.graphics.Canvas): Float {
                canvas.drawText(title, 32f, 38f, titleP)
                canvas.drawText(subtitle, 32f, 54f, subP)
                canvas.drawRect(30f, 64f, 565f, 84f, hdrBg)
                headers.forEachIndexed { idx, h -> canvas.drawText(h, colX[idx], 77f, hdrTxt) }
                return 84f
            }

            var y = drawHeader(c)
            rows.forEach { row ->
                if (y > 802f) {
                    doc.finishPage(page)
                    pageNum++
                    page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNum).create())
                    c = page.canvas
                    y = drawHeader(c)
                }
                c.drawRect(30f, y, 565f, y + 19f, borderP)
                row.forEachIndexed { idx, cell -> c.drawText(cell, colX[idx], y + 13f, rowTxt) }
                y += 19f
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

    /**
     * Shapath Patra (Seller Declaration) PDF in Table + Declaration format using Store Name.
     */
    fun exportShapathPatraPdf(
        context: Context,
        device: PhoneDevice,
        shop: ShopConfig,
        language: String = ShapathLanguage.BILINGUAL
    ): Result<Uri> {
        return try {
            val doc = PdfDocument()
            val storeName = storeTitle(shop)
            val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
            val c = page.canvas
            val headerPaint = Paint().apply {
                color = Color.rgb(30, 58, 138)
                textSize = 16f
                typeface = Typeface.DEFAULT_BOLD
            }
            val subPaint = Paint().apply { color = Color.DKGRAY; textSize = 10.5f }
            val boldPaint = Paint().apply { color = Color.BLACK; textSize = 10f; typeface = Typeface.DEFAULT_BOLD }
            val borderP = Paint().apply { color = Color.rgb(203, 213, 225); strokeWidth = 0.8f; style = Paint.Style.STROKE }

            var y = 42f
            c.drawText("SHAPATH PATRA / शपथ पत्र (SELLER DECLARATION)", 36f, y, headerPaint); y += 18f
            c.drawText("$storeName | Ph: ${shop.phone} | Date: ${Formatters.dateTime(device.purchasedAt)}", 36f, y, subPaint); y += 18f

            val tableRows = listOf(
                "Seller Name (विक्रेता)" to device.customerName,
                "Mobile Number (मोबाइल)" to device.customerPhone,
                "Address (पता)" to device.customerAddress.ifBlank { "-" },
                "ID Proof (${device.kycDocType})" to device.kycDocNumber.ifBlank { "Verified" },
                "Device Model" to "${device.brand} ${device.model} (${device.ram}/${device.storage}, ${device.color})",
                "IMEI Number" to device.imei,
                "Purchase Amount" to "${Formatters.currency(device.buyPrice)} (${device.paymentMode})"
            )
            tableRows.forEach { (k, v) ->
                c.drawRect(36f, y, 559f, y + 20f, borderP)
                c.drawText(k, 44f, y + 14f, boldPaint)
                c.drawText(v, 220f, y + 14f, subPaint)
                y += 20f
            }
            y += 18f

            val englishDecl = """
DECLARATION (ENGLISH):
I, ${device.customerName}, hereby declare that the above mobile phone bearing IMEI ${device.imei} is my bonafide personal property, is not stolen, lost, financed under any active EMI/lock, or involved in any illegal activity. I am selling it voluntarily to $storeName with full ownership rights and valid KYC. I accept full legal responsibility if any ownership dispute arises in the future.
            """.trimIndent()

            val hindiDecl = """
शपथ पत्र / घोषणा (हिंदी):
मैं, ${device.customerName}, एतद्द्वारा सत्यनिष्ठा से घोषणा करता/करती हूँ कि उपरोक्त मोबाइल फोन (IMEI: ${device.imei}) मेरी वैध व्यक्तिगत संपत्ति है। यह फोन चोरी का नहीं है, किसी ईएमआई/फाइनेंस या कानूनी विवाद में नहीं है। मैं इसे स्वेच्छा से अपने वैध केवाईसी दस्तावेज़ों के साथ $storeName को बेच रहा/रही हूँ। भविष्य में किसी भी स्वामित्व विवाद की पूर्ण कानूनी जिम्मेदारी मेरी होगी।
            """.trimIndent()

            val bodyText = when (language) {
                ShapathLanguage.ENGLISH -> englishDecl
                ShapathLanguage.HINDI -> hindiDecl
                else -> "$hindiDecl\n\n$englishDecl"
            }
            y += drawWrappedText(c, bodyText, 36f, y, 523, 10.5f, Color.DKGRAY) + 48f

            c.drawText("Seller Signature (विक्रेता हस्ताक्षर): _______________________", 36f, y.coerceAtMost(760f), subPaint)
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
                val row = if (includeCostAndProfit) {
                    base + listOf(
                        t.costBasis.toString(), t.profit.toString(), t.paidAmount.toString(),
                        t.cashAmount.toString(), t.upiAmount.toString(), t.dueAmount.toString(),
                        t.paymentMode, t.paymentStatus
                    )
                } else {
                    base + listOf(t.paidAmount.toString(), t.dueAmount.toString(), t.paymentMode, t.paymentStatus)
                }
                sb.appendLine(row.joinToString(",") { "\"${it.replace("\"", "\"\"")}\"" })
            }
            val file = getReportFile(context, "Report_${System.currentTimeMillis()}.csv")
            file.writeText(sb.toString())
            Result.success(uriForFile(context, file))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun buildSaleBillWhatsAppText(txn: Transaction, device: PhoneDevice?, shop: ShopConfig): String {
        val storeName = storeTitle(shop)
        val model = device?.let { "${it.brand} ${it.model}".trim() } ?: txn.itemTitle
        val ramStorage = device?.let { "${it.ram} / ${it.storage}" } ?: "-"
        val warranty = if (txn.warrantyDays > 0) txn.warrantyDays else shop.defaultWarrantyDays
        return buildString {
            appendLine("*$storeName — Retail Invoice*")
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
