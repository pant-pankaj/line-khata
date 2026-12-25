package `in`.linekhata.app

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

object Share {
    fun reminder(context: Context, c: Customer, business: String, upi: String) {
        var text = context.getString(R.string.reminder_text, c.name, c.balance, business)
        if (upi.isNotBlank()) text += "\n" + context.getString(R.string.upi_line, upi)
        val number = Billing.whatsappNumber(c.phone)
        val intent = if (number != null) {
            Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$number?text=" + Uri.encode(text)))
        } else {
            Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)
        }
        context.startActivity(intent)
    }

    fun receipt(context: Context, c: Customer, p: Payment, business: String) {
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(300, 420, 1).create())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        var y = 40f
        fun line(text: String, size: Float = 13f, bold: Boolean = false) {
            paint.textSize = size; paint.isFakeBoldText = bold
            val max = 260f
            var rest = text
            do {
                val n = paint.breakText(rest, true, max, null).coerceAtLeast(1)
                page.canvas.drawText(rest.take(n), 20f, y, paint)
                rest = rest.drop(n); y += size + 9
            } while (rest.isNotEmpty())
        }
        line(business, 18f, true)
        line(context.getString(R.string.receipt_title), 15f)
        y += 12
        line("#${p.id}")
        line("${context.getString(R.string.receipt_date)}: ${p.date}")
        line("${context.getString(R.string.receipt_from)}: ${c.name}")
        line("${context.getString(R.string.receipt_mode)}: ${context.getString(if (p.mode == "UPI") R.string.upi else R.string.cash)}")
        line("₹${p.amount}", 26f, true)
        line("${context.getString(R.string.receipt_balance)}: " + when {
            c.balance > 0 -> context.getString(R.string.due, c.balance)
            c.balance < 0 -> context.getString(R.string.advance, -c.balance)
            else -> context.getString(R.string.paid)
        })
        doc.finishPage(page)
        val file = File(File(context.cacheDir, "receipts").apply { mkdirs() }, "receipt-${p.id}.pdf")
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).setType("application/pdf")
            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, null))
    }
}
