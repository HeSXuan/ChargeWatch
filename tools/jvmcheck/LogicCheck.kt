import com.chargewatch.app.core.diagnostics.SelfTest

/**
 * CLI harness for the same pure calculations used by the app.
 * Kept ASCII-only on purpose: it is run from PowerShell/CI where console encodings vary.
 */
fun main() {
    val results = SelfTest.run()
    var failed = 0
    results.forEachIndexed { index, item ->
        if (item.passed) {
            println("PASS #${index + 1}")
        } else {
            failed++
            println("FAIL #${index + 1} ${item.name} :: ${item.detail}")
        }
    }
    println("TOTAL=${results.size} FAILED=$failed")
    if (failed > 0) kotlin.system.exitProcess(1)
}
