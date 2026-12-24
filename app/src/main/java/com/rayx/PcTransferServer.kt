package com.rayx

import android.content.Context
import java.io.*
import java.net.*
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** PIN-protected HTTP file bridge for computers on the same local network. */
class PcTransferServer(context: Context) {
    private val app = context.applicationContext
    private val running = AtomicBoolean(false)
    private val workers = Executors.newCachedThreadPool()
    @Volatile private var listener: ServerSocket? = null
    @Volatile private var pin = ""
    val isRunning: Boolean get() = running.get()

    @Synchronized fun start(accessPin: String) {
        require(accessPin.matches(Regex("[0-9]{6}"))) { "PIN must contain six digits." }
        if (running.get()) return
        val socket = ServerSocket(PORT)
        socket.reuseAddress = true
        listener = socket
        pin = accessPin
        running.set(true)
        Thread({
            while (running.get()) {
                try {
                    val client = socket.accept()
                    workers.execute { handle(client) }
                } catch (_: Exception) { if (running.get()) stop() }
            }
        }, "RayX-PC-accept").apply { isDaemon = true; start() }
    }

    @Synchronized fun stop() {
        running.set(false)
        try { listener?.close() } catch (_: Exception) { }
        listener = null
        pin = ""
    }

    fun localAddress(): String? {
        return try {
        val all = NetworkInterface.getNetworkInterfaces() ?: return null
        val found = mutableListOf<Pair<Int, String>>()
        while (all.hasMoreElements()) {
            val network = all.nextElement()
            if (!network.isUp || network.isLoopback) continue
            val label = (network.name + network.displayName).lowercase()
            val rank = if (label.contains("wlan") || label.contains("wifi") || label.contains("ap")) 0 else 1
            network.interfaceAddresses.forEach {
                val a = it.address
                if (a is Inet4Address && !a.isLoopbackAddress && !a.isLinkLocalAddress) found.add(rank to a.hostAddress.orEmpty())
            }
        }
        found.minByOrNull { it.first }?.second
        } catch (_: Exception) { null }
    }

    private fun handle(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 30_000
            val input = BufferedInputStream(s.getInputStream())
            val output = BufferedOutputStream(s.getOutputStream())
            try {
                val request = line(input)?.split(' ') ?: return
                if (request.size < 2) { reply(output, 400, "Bad Request", "Invalid request"); return }
                val method = request[0].uppercase()
                val target = request[1]
                val headers = mutableMapOf<String, String>()
                while (true) {
                    val h = line(input) ?: break
                    if (h.isEmpty()) break
                    val i = h.indexOf(':')
                    if (i > 0) headers[h.substring(0, i).trim().lowercase()] = h.substring(i + 1).trim()
                }
                val route = target.substringBefore('?')
                val query = target.substringAfter('?', "").split('&').mapNotNull {
                    val i = it.indexOf('=')
                    if (i < 0) null else URLDecoder.decode(it.substring(0, i), "UTF-8") to URLDecoder.decode(it.substring(i + 1), "UTF-8")
                }.toMap()
                if (query["pin"] != pin || pin.isBlank()) { reply(output, 401, "Unauthorized", "Invalid or missing Ray-X PIN"); return }
                when {
                    route == "/" && method == "GET" -> reply(output, 200, "OK", page(pin), "text/html; charset=utf-8")
                    route == "/api/files" && method == "GET" -> {
                        val files = received().listFiles()?.filter { it.isFile && !it.name.endsWith(".part") }?.sortedByDescending { it.lastModified() }.orEmpty()
                        val json = files.joinToString("[", "]") { f ->
                            "{\"name\":\"" + escapeJson(f.name) + "\",\"size\":" + f.length() + ",\"url\":\"/download?pin=" + pin + "&name=" + enc(f.name) + "\"}"
                        }
                        reply(output, 200, "OK", json, "application/json")
                    }
                    route == "/download" && method == "GET" -> {
                        val f = safeFile(query["name"].orEmpty())
                        if (f == null || !f.isFile || f.name.endsWith(".part")) { reply(output, 404, "Not Found", "File not found"); return }
                        output.write(("HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nContent-Length: " + f.length() + "\r\nContent-Disposition: attachment; filename=\"" + f.name.replace("\"", "") + "\"\r\nConnection: close\r\n\r\n").toByteArray())
                        FileInputStream(f).use { it.copyTo(output, 65536) }
                        output.flush()
                    }
                    route == "/upload" && method == "POST" -> {
                        val name = safeName(query["name"].orEmpty())
                        val size = headers["content-length"]?.toLongOrNull()
                        if (name.isBlank() || size == null || size < 0) { reply(output, 400, "Bad Request", "Missing file name or content length"); return }
                        val dir = received()
                        if (dir.usableSpace < size + 1024) { reply(output, 507, "Insufficient Storage", "Not enough free space"); return }
                        val targetFile = uniqueFile(dir, name)
                        val partial = File(dir, targetFile.name + ".part")
                        try {
                            FileOutputStream(partial).use { out ->
                                val buffer = ByteArray(65536)
                                var remaining = size
                                while (remaining > 0) {
                                    val n = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                                    if (n < 0) throw EOFException("Upload ended early")
                                    out.write(buffer, 0, n)
                                    remaining -= n
                                }
                                out.fd.sync()
                            }
                            if (!partial.renameTo(targetFile)) throw IOException("Could not finish saving the file")
                            reply(output, 201, "Created", "Uploaded " + targetFile.name)
                        } catch (e: Exception) {
                            partial.delete()
                            reply(output, 400, "Bad Request", e.message ?: "Upload failed")
                        }
                    }
                    else -> reply(output, 404, "Not Found", "Route not found")
                }
            } catch (e: Exception) {
                try { reply(output, 500, "Server Error", e.message ?: "Request failed") } catch (_: Exception) { }
            }
        }
    }

    private fun received(): File {
        val dir = app.getExternalFilesDir("Received") ?: File(app.filesDir, "Received")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }
    private fun safeFile(raw: String): File? {
        val name = safeName(raw)
        if (name.isBlank()) return null
        val base = received().canonicalFile
        val candidate = File(base, name).canonicalFile
        return candidate.takeIf { it.parentFile == base }
    }
    private fun safeName(raw: String): String = raw.replace('\\', '/').substringAfterLast('/').trim()
        .filter { it >= ' ' && it != '\u007f' && it !in "<>:\"|?*" }.take(180)
    private fun uniqueFile(dir: File, name: String): File {
        var f = File(dir, name)
        if (!f.exists()) return f
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        val stem = name.substring(0, dot)
        val ext = name.substring(dot)
        var i = 1
        while (f.exists()) { f = File(dir, stem + " (" + i++ + ")" + ext) }
        return f
    }
    private fun line(input: BufferedInputStream): String? {
        val out = ByteArrayOutputStream()
        while (out.size() < 16384) {
            val b = input.read()
            if (b < 0) return if (out.size() == 0) null else out.toString("UTF-8")
            if (b == 10) break
            if (b != 13) out.write(b)
        }
        return out.toString("UTF-8")
    }
    private fun reply(out: BufferedOutputStream, code: Int, reason: String, body: String, type: String = "text/plain; charset=utf-8") {
        val bytes = body.toByteArray(Charsets.UTF_8)
        out.write(("HTTP/1.1 " + code + " " + reason + "\r\nContent-Type: " + type + "\r\nContent-Length: " + bytes.size + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").toByteArray())
        out.write(bytes); out.flush()
    }
    private fun enc(value: String) = URLEncoder.encode(value, "UTF-8")
    private fun escapeJson(value: String) = value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r")

    private fun page(accessPin: String) = """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><title>Ray-X PC Connect</title><style>body{font:16px system-ui;background:#0b1018;color:#f4f7fb;margin:0;padding:24px}main{max-width:760px;margin:auto}section{background:#151e2b;border:1px solid #304055;border-radius:18px;padding:18px;margin:14px 0}button{background:#e34b58;color:white;border:0;border-radius:10px;padding:12px 16px;font-weight:700}li{margin:12px 0;overflow-wrap:anywhere}small{color:#aab7c8}a{color:#ff7884}</style></head><body><main><h1>Ray-X <small>PC Connect</small></h1><p>Connected to your phone over the local network.</p><section><h2>Send files to phone</h2><input id="files" type="file" multiple><button onclick="upload()">Upload selected</button><p id="status"></p></section><section><h2>Files received on phone</h2><button onclick="loadFiles()">Refresh list</button><ul id="list"></ul></section><small>PIN-protected local connection. Stop PC Connect in Ray-X when finished.</small></main><script>const pin="$accessPin";async function loadFiles(){const r=await fetch('/api/files?pin='+pin);if(!r.ok)return;const a=await r.json();document.getElementById('list').innerHTML=a.map(f=>'<li>'+esc(f.name)+' ('+size(f.size)+') — <a href="'+f.url+'">Download</a></li>').join('')||'<li>No files yet</li>'}async function upload(){for(const f of [...document.getElementById('files').files]){document.getElementById('status').textContent='Uploading '+f.name+'…';const r=await fetch('/upload?pin='+pin+'&name='+encodeURIComponent(f.name),{method:'POST',headers:{'Content-Type':'application/octet-stream'},body:f});if(!r.ok){document.getElementById('status').textContent=await r.text();return}}document.getElementById('status').textContent='Upload complete';document.getElementById('files').value='';loadFiles()}function size(n){return n<1048576?(n/1024).toFixed(1)+' KB':(n/1048576).toFixed(1)+' MB'}function esc(s){return s.replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]))}loadFiles()</script></body></html>"""

    companion object { const val PORT = 8080 }
}
