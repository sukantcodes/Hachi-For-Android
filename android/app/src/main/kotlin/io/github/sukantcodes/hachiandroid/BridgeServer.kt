package io.github.sukantcodes.hachiandroid

import fi.iki.elonen.NanoHTTPD

/** Loopback-only HTTP front for [BridgeHandler]. Binds 127.0.0.1 on an ephemeral port. */
class BridgeServer(private val handler: BridgeHandler) : NanoHTTPD("127.0.0.1", 0) {
    val url: String get() = "http://127.0.0.1:$listeningPort"

    override fun serve(session: IHTTPSession): Response {
        val body: String? = if (session.method == Method.POST) {
            val files = HashMap<String, String>()
            session.parseBody(files)
            files["postData"] ?: ""
        } else {
            null
        }
        val r = handler.handle(session.method.name, session.uri, session.headers["authorization"], body)
        val status = Response.Status.lookup(r.status) ?: Response.Status.INTERNAL_ERROR
        return newFixedLengthResponse(status, "application/json", r.body)
    }
}
