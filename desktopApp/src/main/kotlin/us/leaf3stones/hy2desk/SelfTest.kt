package us.leaf3stones.hy2desk

import us.leaf3stones.hy2desk.platform.SystemProxy
import java.util.concurrent.TimeUnit

/**
 * Headless smoke test for packaged builds: `hy2desk --self-test`.
 *
 * Verifies that the bundled core resource is present and runs on this OS, and
 * (where the desktop supports it) that system proxy settings can be captured,
 * changed and restored exactly. Used by CI on every packaged platform.
 */
object SelfTest {
    private fun run(vararg command: String): Pair<Int, String> = try {
        val process = ProcessBuilder(*command).redirectErrorStream(true).start()
        val out = process.inputStream.bufferedReader().use { it.readText() }
        if (!process.waitFor(15, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            -1 to out
        } else {
            process.exitValue() to out
        }
    } catch (e: Exception) {
        -1 to (e.message ?: e.javaClass.simpleName)
    }

    fun run(): Int {
        var ok = true
        fun check(name: String, condition: Boolean, detail: String = "") {
            println((if (condition) "PASS " else "FAIL ") + name + if (detail.isNotEmpty()) " — $detail" else "")
            if (!condition) ok = false
        }

        println("hy2desk ${AppInfo.VERSION} self-test (${AppPaths.os}/${AppPaths.corePlatform})")
        val hasCore = AppPaths.coreResourceAvailable()
        check("core resource ${AppPaths.coreBinaryName}", hasCore)
        if (hasCore) {
            val binary = AppPaths.coreBinary()
            val (code, out) = run(binary.toString(), "version")
            val firstLine = out.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
            check("core runs", code == 0, if (code == 0) firstLine else "exit $code: $firstLine")
        }

        if (SystemProxy.supported) {
            val before = try {
                SystemProxy.capture()
            } catch (e: Exception) {
                println("capture threw: ${e.message}")
                null
            }
            check("system proxy capture", before != null)
            if (before != null) {
                val applied = try {
                    SystemProxy.apply(18099, before)
                } catch (e: Exception) {
                    println("apply threw: ${e.message}")
                    false
                }
                check("system proxy apply", applied)
                if (applied) {
                    val during = SystemProxy.capture()
                    check("system proxy changed", during != before)
                }
                val restored = try {
                    SystemProxy.restore(before)
                } catch (e: Exception) {
                    println("restore threw: ${e.message}")
                    false
                }
                val after = SystemProxy.capture()
                val same = restored && after == before
                check("system proxy restore", same)
                if (!same) {
                    println("before: $before")
                    println("after:  $after")
                }
            }
        } else {
            println("SKIP system proxy: not supported on this desktop")
        }

        println(if (ok) "SELF-TEST OK" else "SELF-TEST FAILED")
        return if (ok) 0 else 1
    }
}
