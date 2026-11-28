package app.finpocket

import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProbeTest {
    @Test
    fun messages() {
        val srv = java.net.ServerSocket(0) // accepts but never answers -> timeout
        listOf("http://127.0.0.1:1", "http://127.0.0.1:${srv.localPort}", "https://127.0.0.1:${srv.localPort}", "http://10.255.255.1:8096", "http://nichtda.invalid:8096")
            .forEach { println("PROBE $it -> ${Net.probe(it)}") }
        srv.close()
    }
}
