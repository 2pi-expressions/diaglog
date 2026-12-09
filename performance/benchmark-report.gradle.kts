// SPDX-FileCopyrightText: 2026 The DiagLog Authors
//
// SPDX-License-Identifier: Apache-2.0

import groovy.json.JsonSlurper
import java.security.MessageDigest
import java.util.HexFormat
import java.util.Locale

val benchmarkLabel = providers.gradleProperty("diaglog.benchmark.label").orElse("")
val benchmarkHost = providers.gradleProperty("diaglog.benchmark.host").orElse("")
val providerNames = linkedMapOf(
    "jul" to "JUL",
    "logback" to "Logback",
    "log4j2" to "Log4j 2",
    "jcl" to "Apache Commons Logging through JUL",
    "tinylog" to "TinyLog"
)
val recordings = layout.buildDirectory.dir("reports/benchmarks")
val suffix = benchmarkLabel.map { if (it.isBlank()) "" else "-$it" }
val dataFiles = (listOf("core") + providerNames.keys).associateWith { route ->
    recordings.zip(suffix) { directory, ending -> directory.file("$route$ending.json") }
}
val environmentFiles = dataFiles.keys.associateWith { route ->
    recordings.zip(suffix) { directory, ending -> directory.file("$route$ending.environment.json") }
}
val rendered = recordings.zip(suffix) { directory, ending -> directory.file("summary$ending.md") }
val start = "<!-- diaglog-benchmarks:start -->"
val end = "<!-- diaglog-benchmarks:end -->"

val renderBenchmarkReport = tasks.register("renderBenchmarkReport") {
    group = "reporting"
    description = "Renders development-machine measurements from the existing core and provider JMH recordings."
    inputs.files(dataFiles.values, environmentFiles.values)
    inputs.property("benchmarkHost", benchmarkHost)
    outputs.file(rendered)
    doLast {
        val measurements = dataFiles.mapValues { (_, file) -> readTrials(file.get().asFile) }
        val provenance = environmentFiles.mapValues { (route, file) ->
            readProvenance(file.get().asFile, dataFiles.getValue(route).get().asFile)
        }
        val gradleVersions = provenance.values.map { it.gradle }.distinct()
        require(gradleVersions.size == 1) { "Combine only trials run with the same Gradle version." }
        val environment = measurements.getValue("core").values.first().environment
        require(measurements.values.flatMap { it.values }.all { it.environment == environment }) {
            "Combine only trials with the same JVM and measurement settings."
        }
        val location = benchmarkHost.get().takeIf(String::isNotBlank)?.let { " with $it" }.orEmpty()
        val threads = quantity(environment.getValue("threads") as Number, "producer thread")
        val forks = quantity(environment.getValue("forks") as Number, "fork")
        val rows = mutableListOf(
            "# DiagLog benchmark report", "", "## Development-machine performance", "", start,
            "These measurements indicate relative performance on a development machine$location. " +
                "The results describe the tested setup and workloads. " +
                "Qualify the actual deployment and its logging destination separately.",
            "Gradle ${gradleVersions.single()} launched JMH ${environment.getValue("jmhVersion")} with $threads and $forks.",
            "The benchmark used JDK ${environment.getValue("jdkVersion")} (${environment.getValue("vmName")}).",
            "Each trial used ${environment.getValue("warmupIterations")} warm-up iterations of " +
                "${environment.getValue("warmupTime")} and ${environment.getValue("measurementIterations")} " +
                "measurement iterations of ${environment.getValue("measurementTime")}.",
            "The provider routes include synchronous dispatch to an in-memory destination. Disk and network I/O are outside the trials.",
            "", "### Logging dependencies resolved for the trials", "",
            "The JUL implementation ships with the JDK shown above. The listed modules are the logging libraries and bindings on each route's classpath.",
            "", "| Route | Resolved logging modules |", "| --- | --- |"
        )
        for ((route, details) in provenance) {
            val modules = details.modules.joinToString(", ") { "`$it`" }
            rows += "| ${providerNames[route] ?: "Core runtime"} | $modules |"
        }
        rows += listOf(
            "", "### Core runtime", "",
            "| Workload | Million operations/s | Sampled p99 (µs) | Allocated bytes/op |",
            "| --- | ---: | ---: | ---: |"
        )
        val core = measurements.getValue("core")
        for ((benchmark, workload) in linkedMapOf(
            "immediate" to "Immediate event",
            "successful" to "Successful operation discarding debug history",
            "activated" to "Scope with deferred history and activation"
        )) {
            val rate = core.getValue(TrialKey(benchmark, "thrpt", null))
            val latency = core.getValue(TrialKey(benchmark, "sample", null))
            rows += "| $workload | ${format(rate.number("score", "ops/us"))} | " +
                "${format(latency.percentile("99.0"))} | ${format(rate.allocated(), 0)} |"
        }
        // The same ordered trials drive both tables so each delta uses the corresponding baseline.
        val comparisons = providerNames.flatMap { (route, name) ->
            val trials = measurements.getValue(route)
            listOf("diagLogEvent" to "DiagLog", "directProviderEvent" to "Direct provider").map { (benchmark, path) ->
                fun metrics(enabled: String): ProviderMetrics {
                    val sample = trials.getValue(TrialKey(benchmark, "sample", enabled))
                    val rate = trials.getValue(TrialKey(benchmark, "thrpt", enabled))
                    return ProviderMetrics(sample.percentile("50.0"), sample.percentile("99.0"), rate.allocated())
                }
                ProviderComparison(name, path, metrics("false"), metrics("true"))
            }
        }
        rows += listOf(
            "", "### Provider baseline with call-site capture disabled", "",
            "DiagLog leaves call-site capture off by default. This is the usual setup when a logging layout does not request caller location.",
            "The DiagLog path starts at DiagLog's API. The direct path starts at the provider's API and still uses the DiagLog adapter.",
            "Both paths use the same destination.",
            "",
            "The median describes a typical call. The p99 is the threshold met by about 99% of sampled calls.",
            "Allocation is the average number of bytes allocated per call in a separate throughput trial.",
            "", "| Provider | Call path | Median (µs) | p99 (µs) | Allocated bytes/op |",
            "| --- | --- | ---: | ---: | ---: |"
        )
        for (comparison in comparisons) {
            val base = comparison.baseline
            rows += "| ${comparison.provider} | ${comparison.path} | ${format(base.median)} | " +
                "${format(base.p99)} | ${format(base.allocation, 0)} |"
        }
        rows += listOf(
            "", "### Call-site capture enabled and its added cost", "",
            "With capture enabled, DiagLog walks the stack of the thread making the logging call.",
            "It skips logging and infrastructure frames to keep the first application frame available, usually including " +
                "the class, method, file and line.",
            "You can opt in with `DiagLoggingConfiguration.builder().captureCallSite(true)`.",
            "The runtime walks the stack when it receives the message, even if buffering eventually discards it.",
            "A retained record keeps its origin if written later. Capture also covers direct provider calls when the " +
                "DiagLog adapter runs on the calling thread.",
            "A throwable can carry its own stack trace, separate from the logging call site.",
            "",
            "Each cell shows the enabled result and the signed difference from the baseline above. " +
                "Differences are calculated before rounding.",
            "A negative difference can occur because timing samples vary between trials.",
            "", "| Provider | Call path | Median (µs) | p99 (µs) | Allocated bytes/op |",
            "| --- | --- | ---: | ---: | ---: |"
        )
        for (comparison in comparisons) {
            val base = comparison.baseline
            val captured = comparison.captured
            rows += "| ${comparison.provider} | ${comparison.path} | ${withDelta(captured.median, base.median)} | " +
                "${withDelta(captured.p99, base.p99)} | ${withDelta(captured.allocation, base.allocation, 0)} |"
        }
        rows += end
        rendered.get().asFile.writeText(rows.joinToString("\n", postfix = "\n"))
    }
}

val qualification = rootProject.layout.projectDirectory.file("docs/contributors/runtime-qualification-results.md")
tasks.register("refreshRuntimeQualification") {
    group = "documentation"
    description = "Updates the measured sections of the tracked DiagLog qualification page."
    dependsOn(renderBenchmarkReport)
    doLast {
        val file = qualification.asFile
        val document = file.readText()
        val report = rendered.get().asFile.readText()
        require(start in document && end in document) { "Benchmark markers are missing from the qualification page." }
        file.writeText(document.substringBefore(start) + start +
            report.substringAfter(start).substringBefore(end) + end + document.substringAfter(end))
    }
}

data class TrialKey(val benchmark: String, val mode: String, val capture: String?)

class Trial(private val data: Map<*, *>) {
    val key = TrialKey(
        (data["benchmark"] as String).substringAfterLast('.'),
        data["mode"] as String,
        (data["params"] as? Map<*, *>)?.get("captureCallSite") as? String
    )
    val environment = listOf(
        "jmhVersion", "jdkVersion", "vmName", "vmVersion", "threads", "forks",
        "warmupIterations", "warmupTime", "measurementIterations", "measurementTime"
    ).associateWith { requireNotNull(data[it]) { "Missing trial setting $it for $key." } }
    private val primary = data["primaryMetric"] as Map<*, *>

    fun number(field: String, unit: String): Double {
        require(primary["scoreUnit"] == unit) { "Unexpected primary unit for $key." }
        return (primary[field] as Number).toDouble()
    }

    fun percentile(percentile: String): Double {
        require(primary["scoreUnit"] == "us/op") { "Unexpected latency unit for $key." }
        val values = primary["scorePercentiles"] as Map<*, *>
        return (values[percentile] as Number).toDouble()
    }

    fun allocated(): Double {
        val secondary = data["secondaryMetrics"] as Map<*, *>
        val allocation = secondary["gc.alloc.rate.norm"] as Map<*, *>
        require(allocation["scoreUnit"] == "B/op") { "Unexpected allocation unit for $key." }
        return (allocation["score"] as Number).toDouble()
    }
}

fun readTrials(file: File): Map<TrialKey, Trial> {
    require(file.isFile) { "Run the core and all provider benchmark tasks before rendering. Missing $file." }
    val data = JsonSlurper().parse(file) as List<*>
    val trials = data.map { Trial(it as Map<*, *>) }
    return trials.associateBy(Trial::key).also {
        require(trials.isNotEmpty() && it.size == trials.size) { "Missing or duplicate trials in $file." }
    }
}

fun format(value: Double, precision: Int = 3): String = "%,.${precision}f".format(Locale.ROOT, value)

fun quantity(count: Number, singular: String): String = "$count $singular" + if (count.toInt() == 1) "" else "s"


data class ProviderMetrics(val median: Double, val p99: Double, val allocation: Double)

data class ProviderComparison(
    val provider: String, val path: String, val baseline: ProviderMetrics, val captured: ProviderMetrics
)

data class BenchmarkProvenance(val gradle: String, val modules: List<String>)

fun readProvenance(file: File, recording: File): BenchmarkProvenance {
    require(file.isFile) { "Rerun the benchmark to record the resolved runtime dependencies. Missing $file." }
    val values = JsonSlurper().parse(file) as Map<*, *>
    val digest = MessageDigest.getInstance("SHA-256").digest(recording.readBytes())
    require(values["recordingSha256"] == HexFormat.of().formatHex(digest)) {
        "Benchmark environment $file does not describe $recording."
    }
    return BenchmarkProvenance(values["gradle"] as String, (values["loggingModules"] as List<*>).map { it as String })
}

fun withDelta(enabled: Double, baseline: Double, precision: Int = 3): String {
    val delta = "%+,.${precision}f".format(Locale.ROOT, enabled - baseline)
    return "${format(enabled, precision)} ($delta)"
}
