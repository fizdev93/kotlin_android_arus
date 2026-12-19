package id.arus.app.core.network

import java.util.concurrent.atomic.AtomicInteger
import okhttp3.Interceptor

/**
 * Counts successful token refreshes. Each request is tagged with the count it was sent under,
 * so a 401 from a request that left before the latest refresh is retried without refreshing again.
 */
class AuthGeneration {
    private val value = AtomicInteger(0)

    val current: Int get() = value.get()

    fun increment(): Int = value.incrementAndGet()

    fun interceptor(): Interceptor = Interceptor { chain ->
        val request = chain.request()
        if (request.tag(Tag::class.java) != null) {
            chain.proceed(request)
        } else {
            chain.proceed(request.newBuilder().tag(Tag::class.java, Tag(current)).build())
        }
    }

    data class Tag(val generation: Int)
}
