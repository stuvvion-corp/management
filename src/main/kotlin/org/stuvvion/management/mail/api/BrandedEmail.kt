package org.stuvvion.management.mail.api

/**
 * Plantilla HTML de marca STUVVION para todos los correos transaccionales (tablas + estilos en línea: la compatibilidad con clientes
 * de correo es la prioridad; no usa SVG ni CSS externo). Siempre produce también la versión de texto plano, que se envía junto al HTML.
 * Todo texto variable se escapa; los enlaces solo se aceptan https:// o http:// (los de desarrollo).
 */
object BrandedEmail {
    data class Action(val label: String, val url: String)
    data class Content(val text: String, val html: String)

    const val DEFAULT_LOGO_URL = "https://manager.stuvvion.com/brand/android-chrome-192x192.png"
    private const val INK = "#0b0b0c"
    private const val ACCENT = "#c0804f"
    private const val MUTED = "#6b7280"
    private const val BORDER = "#e5e7eb"
    private const val FONT = "-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,'Helvetica Neue',Arial,sans-serif"

    fun render(
        title: String,
        paragraphs: List<String>,
        action: Action? = null,
        details: List<Pair<String, String>> = emptyList(),
        footerNote: String? = null,
        preheader: String = title,
        logoUrl: String = DEFAULT_LOGO_URL,
    ): Content {
        val safeAction = action?.takeIf { it.url.startsWith("https://") || it.url.startsWith("http://") }
        val text = buildString {
            append(title).append("\n\n")
            paragraphs.forEach { append(it).append("\n\n") }
            safeAction?.let { append(it.label).append(": ").append(it.url).append("\n\n") }
            if (details.isNotEmpty()) { details.forEach { (k, v) -> append(k).append(": ").append(v).append('\n') }; append('\n') }
            footerNote?.let { append(it).append("\n\n") }
            append("STUVVION · https://stuvvion.com")
        }
        val body = buildString {
            append("""<h1 style="margin:0 0 16px;font-size:22px;line-height:30px;font-weight:700;color:$INK;">${esc(title)}</h1>""")
            paragraphs.forEach { append("""<p style="margin:0 0 16px;font-size:15px;line-height:24px;color:#374151;">${esc(it)}</p>""") }
            safeAction?.let {
                append("""<table role="presentation" cellpadding="0" cellspacing="0" border="0" style="margin:8px 0 24px;"><tr><td style="border-radius:10px;background:$INK;">""")
                append("""<a href="${esc(it.url)}" target="_blank" style="display:inline-block;padding:13px 26px;font-size:15px;font-weight:600;color:#ffffff;text-decoration:none;border-radius:10px;">${esc(it.label)}</a></td></tr></table>""")
                append("""<p style="margin:0 0 16px;font-size:12px;line-height:18px;color:$MUTED;">Si el botón no funciona, copia este enlace en tu navegador:<br><a href="${esc(it.url)}" style="color:$ACCENT;word-break:break-all;">${esc(it.url)}</a></p>""")
            }
            if (details.isNotEmpty()) {
                append("""<table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" style="margin:8px 0 20px;border:1px solid $BORDER;border-radius:10px;border-collapse:separate;">""")
                details.forEachIndexed { i, (k, v) ->
                    val top = if (i == 0) "" else "border-top:1px solid $BORDER;"
                    append("""<tr><td style="padding:11px 16px;font-size:13px;color:$MUTED;$top">${esc(k)}</td><td align="right" style="padding:11px 16px;font-size:14px;font-weight:600;color:$INK;$top">${esc(v)}</td></tr>""")
                }
                append("</table>")
            }
            footerNote?.let { append("""<p style="margin:0;font-size:13px;line-height:20px;color:$MUTED;">${esc(it)}</p>""") }
        }
        val html = """<!DOCTYPE html><html lang="es"><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="x-apple-disable-message-reformatting"><title>${esc(title)}</title></head>
<body style="margin:0;padding:0;background:#f3f4f6;font-family:$FONT;">
<div style="display:none;max-height:0;overflow:hidden;opacity:0;">${esc(preheader)}</div>
<table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" style="background:#f3f4f6;"><tr><td align="center" style="padding:32px 16px;">
<table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" style="max-width:560px;background:#ffffff;border-radius:16px;overflow:hidden;border:1px solid $BORDER;">
<tr><td style="background:$INK;padding:22px 32px;border-bottom:3px solid $ACCENT;">
<table role="presentation" cellpadding="0" cellspacing="0" border="0"><tr>
<td style="padding-right:12px;"><img src="${esc(logoUrl)}" width="36" height="36" alt="" style="display:block;border:0;border-radius:8px;"></td>
<td style="font-size:18px;font-weight:700;letter-spacing:2px;color:#ffffff;">STUVVION</td></tr></table></td></tr>
<tr><td style="padding:32px;">$body</td></tr>
<tr><td style="padding:20px 32px;background:#fafafa;border-top:1px solid $BORDER;font-size:12px;line-height:18px;color:$MUTED;">
Este mensaje fue enviado por STUVVION. Nunca te pediremos tu contraseña ni datos de tu tarjeta por correo.<br>© 2026 STUVVION · <a href="https://stuvvion.com" style="color:$MUTED;">stuvvion.com</a></td></tr>
</table></td></tr></table></body></html>"""
        return Content(text, html)
    }

    internal fun esc(s: String): String = buildString(s.length + 16) {
        for (c in s) when (c) { '&' -> append("&amp;"); '<' -> append("&lt;"); '>' -> append("&gt;"); '"' -> append("&quot;"); '\'' -> append("&#39;"); else -> append(c) }
    }
}
