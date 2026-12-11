package com.kiloxgo.komics

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.Dns
import okhttp3.Request
import org.json.JSONObject
import java.net.InetAddress
import java.util.concurrent.TimeUnit

/**
 * 哔咔的域名在部分网络里会被解析到错误地址。picacomic.com 的所有子域都在 Cloudflare 上，
 * 所以直接连 Cloudflare 的地址，TLS 仍用原域名，证书校验不变。
 * 地址先用内置的两个，再从智能 DNS 服务按运营商线路取一批；连不上时 OkHttp 会依次换下一个。
 */
internal object PicaNetwork : Dns {
    private val factoryIps = listOf("172.66.173.71", "104.20.42.9")
    private val resolvers = listOf("macapi1.com", "macapi2.com", "macapi3.top")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var discovered: List<String> = emptyList()
    @Volatile private var discovering = false
    @Volatile private var discoveredAt = 0L

    private fun handles(host: String) = host == "picacomic.com" || host.endsWith(".picacomic.com")

    override fun lookup(hostname: String): List<InetAddress> {
        if (!handles(hostname)) return Dns.SYSTEM.lookup(hostname)
        discover()
        return (discovered + factoryIps).distinct().map { ip ->
            InetAddress.getByAddress(hostname, ip.split('.').map { it.toInt().toByte() }.toByteArray())
        }
    }

    /** 每 6 小时最多刷新一次地址池，在后台进行，不阻塞当前请求。 */
    private fun discover() {
        if (discovering || System.currentTimeMillis() - discoveredAt < TimeUnit.HOURS.toMillis(6)) return
        discovering = true
        scope.launch {
            try {
                val client = Http.client.newBuilder().connectTimeout(6, TimeUnit.SECONDS)
                    .readTimeout(8, TimeUnit.SECONDS).build()
                for (resolver in resolvers) {
                    val ips = runCatching {
                        client.newCall(Request.Builder()
                            .url("https://$resolver/app/picacomic/dns/resolve?domain=picacomic.com").build())
                            .execute().use { response -> parse(response.body?.string().orEmpty()) }
                    }.getOrDefault(emptyList())
                    if (ips.isNotEmpty()) {
                        discovered = ips
                        discoveredAt = System.currentTimeMillis()
                        break
                    }
                }
            } finally {
                discovering = false
            }
        }
    }

    /** 各线路的地址交错排列，任一线路不通时很快轮到其他线路。 */
    private fun parse(text: String): List<String> {
        val lines = JSONObject(text).getJSONObject("data").getJSONObject("lines")
        val groups = lines.keys().asSequence().mapNotNull { key ->
            val line = lines.getJSONObject(key)
            if (line.optString("status", "ok") != "ok") return@mapNotNull null
            val ips = line.optJSONArray("ips") ?: return@mapNotNull null
            List(ips.length()) { ips.getString(it) }.filter { ip -> ip.split('.').size == 4 && ip.split('.').all { it.toIntOrNull() in 0..255 } }
        }.toList()
        val result = mutableListOf<String>()
        val longest = groups.maxOfOrNull { it.size } ?: 0
        for (index in 0 until longest) groups.forEach { group -> group.getOrNull(index)?.let(result::add) }
        return result.distinct()
    }
}
