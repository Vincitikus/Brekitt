package com.vincitikus.emulationstore.data.romm

import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.io.IOException

/**
 * Adds a server's credentials to requests for that server only.
 *
 * A request can carry its own [ServerAuth] as a tag (used while testing a new connection);
 * otherwise the saved servers from [servers] are matched by address. Cover art hosted elsewhere
 * never receives a token or password.
 */
class ServerAuthInterceptor(
    private val servers: () -> List<ServerConfig>,
    private val allowHttp: () -> Boolean = { true },
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!request.isHttps && !allowHttp()) {
            throw IOException("Insecure (http) connections are turned off in Settings.")
        }
        request.header("Authorization")?.let { return proceed(chain, request, it) }
        val tagged = request.tag(ServerAuth::class.java)
        val header = when {
            tagged != null && tagged != ServerAuth.None -> tagged.header()
            // The longest matching base wins when two servers share a host.
            else -> servers().filter { it.owns(request.url) }.maxByOrNull { it.baseUrl.encodedPath.length }?.auth?.header()
        } ?: return chain.proceed(request)
        return proceed(chain, request.newBuilder().header("Authorization", header).build(), header)
    }

    /**
     * A server that answers http by pointing to its https address is asked there again with the
     * sign-in, which is dropped on the way when the address changes. Only the same machine gets
     * it, and only on the way to https.
     */
    private fun proceed(chain: Interceptor.Chain, request: Request, header: String): Response {
        val response = chain.proceed(request)
        val moved = response.request
        val refused = response.code == 401 || response.code == 403
        if (!refused || request.isHttps || !moved.isHttps || moved.url.host != request.url.host || moved.header("Authorization") != null) return response
        response.close()
        return chain.proceed(moved.newBuilder().header("Authorization", header).build())
    }
}
