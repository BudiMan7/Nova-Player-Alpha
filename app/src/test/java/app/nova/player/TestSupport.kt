package app.nova.player

import android.view.Surface
import java.util.concurrent.TimeoutException

/** A Surface without running its (stubbed) constructor; fakes never touch it. */
fun fakeSurface(): Surface {
    val f = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe")
    f.isAccessible = true
    val unsafe = f.get(null) as sun.misc.Unsafe
    return unsafe.allocateInstance(Surface::class.java) as Surface
}

/** Polls until [check] stops throwing; use for effects that happen on another thread. */
fun eventually(timeoutMs: Long = 3000, check: () -> Unit) {
    val end = System.nanoTime() + timeoutMs * 1_000_000
    var last: Throwable? = null
    while (System.nanoTime() < end) {
        try {
            check()
            return
        } catch (e: Exception) { // a not-yet-available value may also throw (empty list, null)
            last = e
        } catch (e: AssertionError) {
            last = e
        }
        Thread.sleep(5)
    }
    throw AssertionError("condition not met within ${timeoutMs}ms", last ?: TimeoutException())
}
