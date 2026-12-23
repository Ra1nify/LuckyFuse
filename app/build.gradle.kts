import java.net.URI
import java.nio.file.FileSystems
import java.nio.file.Files
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.jetbrains.kotlin.plugin.serialization)
}

// Build-time scope controller.
// Scope flags are read from, highest priority first:
//   1. CLI:        -Pluckyfuse.scope.opcamerapro=1
//   2. Env:        ORG_GRADLE_PROJECT_luckyfuse.scope.opcamerapro=1
//   3. Local file: luckyfuse.scope.opcamerapro=1 in local.properties
//   4. Default:    all scopes disabled
// Unknown keys and invalid values are ignored with a warning.
val SCOPE_PREFIX = "luckyfuse.scope."

/** Local properties file shared by the scope and version controllers. */
val localPropsFile = rootProject.file("local.properties")

/** Supported scope keys; must match the keys in SCOPE_KEEP_CLASSES below. */
val SCOPE_KEYS = listOf("opcamerapro", "virtualtablet", "bbshow", "oshin")

/**
 * Parses a scope flag. Only 1/0/true/false are accepted (case-insensitive); other values return null.
 */
fun parseScopeFlag(raw: String?): Boolean? {
    return when (raw?.trim()?.lowercase()) {
        "1", "true" -> true
        "0", "false" -> false
        else -> null
    }
}

/**
 * Validates scope entries. Unknown keys and invalid values are ignored with a warning.
 */
fun collectScopeFlags(source: String, entries: Map<String, String?>): Map<String, Boolean> = buildMap {
    entries.forEach { (rawKey, rawValue) ->
        val key = rawKey.trim().lowercase()
        if (rawValue.isNullOrBlank()) return@forEach
        if (key !in SCOPE_KEYS) {
            println(
                "[LuckyFuse Scope] WARN unknown scope key '$key' (from $source), ignored; " +
                    "supported keys: ${SCOPE_KEYS.joinToString()}"
            )
            return@forEach
        }
        val flag = parseScopeFlag(rawValue)
        if (flag == null) {
            println(
                "[LuckyFuse Scope] WARN invalid scope value '$rawValue' for '$key' (from $source), ignored; " +
                    "use 1/true or 0/false"
            )
            return@forEach
        }
        put(key, flag)
    }
}

/** `luckyfuse.scope.*` entries from local.properties. */
val fileScopeEntries: Map<String, String?> = buildMap {
    if (localPropsFile.exists()) {
        val props = Properties()
        runCatching { localPropsFile.inputStream().use { props.load(it) } }
            .onFailure { println("[LuckyFuse Scope] WARN failed to read local.properties: ${it.message}") }
        props.stringPropertyNames()
            .filter { it.startsWith(SCOPE_PREFIX) }
            .forEach { put(it.removePrefix(SCOPE_PREFIX), props.getProperty(it)) }
    }
}

/** `-P` and `ORG_GRADLE_PROJECT_` scope properties. */
val gradleScopeEntries: Map<String, String?> =
    providers.gradlePropertiesPrefixedBy(SCOPE_PREFIX).orNull
        ?.mapKeys { (name, _) -> name.removePrefix(SCOPE_PREFIX) }
        ?: emptyMap()

/** File values are the base; CLI and environment values override them. */
val scopeMap: Map<String, Boolean> = buildMap {
    putAll(collectScopeFlags("local.properties", fileScopeEntries))
    putAll(collectScopeFlags("CLI / environment", gradleScopeEntries))
}

if (scopeMap.isEmpty()) {
    println("[LuckyFuse Scope] WARN no luckyfuse.scope.* config found; no scope will be packaged.")
    println(
        "[LuckyFuse Scope] WARN set scopes with -Pluckyfuse.scope.<key>=1, " +
            "ORG_GRADLE_PROJECT_luckyfuse.scope.<key>=1, or local.properties"
    )
} else {
    val unspecified = SCOPE_KEYS.filterNot { it in scopeMap }
    if (unspecified.isNotEmpty()) {
        println(
            "[LuckyFuse Scope] WARN scopes not configured, treated as disabled: ${unspecified.joinToString()}; " +
                "set 1 to keep them"
        )
    }
}

/** Unspecified scopes are disabled; a scope is packaged only when set to 1. */
fun isScopeIncluded(scopeKey: String): Boolean = scopeMap[scopeKey] == true

val scopeOPCamerapro = isScopeIncluded("opcamerapro")
val scopeVirtualTablet = isScopeIncluded("virtualtablet")
val scopeBbShow = isScopeIncluded("bbshow")
val scopeOShin = isScopeIncluded("oshin")

/**
 * Scope + layering boundary checks, run as the `verifyScopeBoundaries` task (hooked into
 * preBuild) instead of at configuration time, so `help`/`clean` stay cheap and the checks
 * participate in up-to-date/input tracking.
 *
 * Scans Kotlin and Java sources for any reference to a hook package — import lines,
 * fully-qualified usages and string literals alike — so the checks cannot be bypassed
 * by avoiding an import. `hooks/loader/SpecRegistry.kt` is the one intentional bridge
 * to all scopes (gated by BuildConfig flags); every other loader file must not reference
 * a disabled scope, or R8 could not remove it.
 */
val verifyScopeBoundaries = tasks.register("verifyScopeBoundaries") {
    group = "verification"
    description = "Fails when an enabled scope references a disabled scope, the shared loader references a disabled scope, or app code references hook packages."

    val hooksDir = file("src/main/java/io/github/ra1nify/luckyfuse/xposed/hooks")
    val appRoot = file("src/main/java/io/github/ra1nify/luckyfuse")
    inputs.dir(hooksDir)
    inputs.dir(appRoot)

    doLast {
        // Hook subdirectory names equal scope keys.
        val dirToScope = mapOf(
            "opcamerapro" to "opcamerapro",
            "virtualtablet" to "virtualtablet",
            "bbshow" to "bbshow",
            "oshin" to "oshin",
        )
        val scopeRef = Regex("""io\.github\.ra1nify\.luckyfuse\.xposed\.hooks\.(\w+|\*)""")

        fun referencedScopes(dir: File): Set<String> {
            if (!dir.isDirectory) return emptySet()
            return dir.walkTopDown()
                .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
                .flatMap { it.readLines().asSequence() }
                .flatMap { scopeRef.findAll(it).map { m -> m.groupValues[1] } }
                .flatMap { ref ->
                    if (ref == "*") dirToScope.values.asSequence() else sequenceOf(ref)
                }
                .mapNotNull { dirToScope[it] }
                .toSet()
        }

        // Cross-scope dependencies among enabled scopes.
        val deps = dirToScope.entries.associate { (dir, scope) ->
            scope to (referencedScopes(hooksDir.resolve(dir)) - scope)
        }
        deps.forEach { (scope, targets) ->
            if (!isScopeIncluded(scope)) return@forEach
            val missing = targets.filterNot { isScopeIncluded(it) }
            if (missing.isNotEmpty()) {
                throw GradleException(
                    "[LuckyFuse Scope] scope '$scope' depends on ${missing.joinToString()}: " +
                        "enable them with -Pluckyfuse.scope.${missing.first()}=1, or disable '$scope'."
                )
            }
        }

        // Shared loader (except the intentional SpecRegistry bridge) must not keep a
        // disabled scope alive past R8.
        val loaderDir = hooksDir.resolve("loader")
        val loaderFilesRefs = if (loaderDir.isDirectory) {
            loaderDir.walkTopDown()
                .filter { it.isFile && (it.extension == "kt" || it.extension == "java") && it.name != "SpecRegistry.kt" }
                .flatMap { f ->
                    f.readLines().mapIndexedNotNull { i, line ->
                        scopeRef.find(line)?.let { "${f.name}:${i + 1} ${line.trim()}" }
                    }
                }
                .toList()
        } else emptyList()
        val loaderDisabledRefs = loaderFilesRefs.filter { line ->
            dirToScope.values.any { scope ->
                line.contains("hooks.$scope") && !isScopeIncluded(scope)
            }
        }
        if (loaderDisabledRefs.isNotEmpty()) {
            throw GradleException(
                "[LuckyFuse Scope] hooks/loader (other than SpecRegistry) references disabled scope(s):\n" +
                    loaderDisabledRefs.joinToString("\n") { "  $it" }
            )
        }

        val summary = deps.filterValues { it.isNotEmpty() }
            .map { (scope, targets) -> "$scope→${targets.joinToString("/")}" }
            .sorted()
        println(
            "[LuckyFuse Scope] boundary check passed " +
                "(cross-scope dependencies: ${if (summary.isEmpty()) "none" else summary.joinToString()})"
        )

        // Layering: app code must not reference hook packages (loader bridge excepted).
        val xposedRoot = appRoot.resolve("xposed")
        val violations = mutableListOf<String>()
        for (srcFile in appRoot.walkTopDown()) {
            if (!srcFile.isFile || (srcFile.extension != "kt" && srcFile.extension != "java")) continue
            if (srcFile.startsWith(xposedRoot)) continue
            var lineNo = 0
            for (line in srcFile.readLines()) {
                lineNo++
                val hit = scopeRef.find(line) ?: continue
                val ref = hit.groupValues[1]
                if (ref == "loader") continue
                violations.add("${srcFile.relativeTo(appRoot).invariantSeparatorsPath}:$lineNo  ${line.trim()}")
            }
        }
        if (violations.isNotEmpty()) {
            throw GradleException(
                "[LuckyFuse Layering] app code must not reference hook packages " +
                    "(except hooks/loader), ${violations.size} violation(s):\n" +
                    violations.joinToString("\n") { "  $it" } +
                    "\nMove shared classes to an app-side package " +
                    "(theme/, asset/, editor/, opcamerapro/, core/) and let hooks depend on it."
            )
        }
        println(
            "[LuckyFuse Layering] layering check passed " +
                "(app code does not reference hook packages)"
        )
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(verifyScopeBoundaries) }

// ═════════════════════════════════════════════════════════════════
// LuckyFuse Scope Keep Rules Generator
//
// Generates per-spec keep rules from the enabled scopes.
// Enabled scopes keep their SpecLoader entry classes; disabled scopes are removed by R8.
// Output: app/build/generated/scopeKeepRules/luckyfuse-scope.keep
// Applied only to release builds.
// ═════════════════════════════════════════════════════════════════

/** SpecLoader classes kept for each scope (module-owned classes). */
val SCOPE_KEEP_CLASSES: Map<String, List<String>> = mapOf(
    "opcamerapro" to listOf("io.github.ra1nify.luckyfuse.xposed.hooks.opcamerapro.OPCameraProSpec"),
    "virtualtablet" to listOf("io.github.ra1nify.luckyfuse.xposed.hooks.virtualtablet.VirtualTabletSpec"),
    "bbshow" to listOf("io.github.ra1nify.luckyfuse.xposed.hooks.bbshow.BBShowSpec"),
    "oshin" to listOf("io.github.ra1nify.luckyfuse.xposed.hooks.oshin.OShinSpec"),
)

fun generateScopeKeepRules(): String {
    val enabledScopes = SCOPE_KEEP_CLASSES.keys.filter { isScopeIncluded(it) }.sorted()
    return buildString {
        appendLine("# LuckyFuse scope keep rules — GENERATED by :app:generateScopeKeepRulesTask.")
        appendLine(
            "# Source: luckyfuse.scope.* (local.properties / -P / ORG_GRADLE_PROJECT_) " +
                "+ SCOPE_KEEP_CLASSES in app/build.gradle.kts."
        )
        appendLine("# DO NOT EDIT — regenerated after scope config changes.")
        appendLine("#")
        appendLine("# Keep rules are emitted only for enabled scopes.")
        appendLine("# Disabled scope spec classes are unreachable and removed by R8.")
        appendLine()
        if (enabledScopes.isEmpty()) {
            appendLine("# (no scope enabled — nothing to keep)")
        } else {
            enabledScopes.forEach { scope ->
                appendLine("# [$scope]")
                SCOPE_KEEP_CLASSES.getValue(scope).forEach { cls ->
                    appendLine("-keep class $cls { *; }")
                }
                appendLine()
            }
        }
    }
}

val scopeKeepRulesFile = layout.buildDirectory
    .file("generated/scopeKeepRules/luckyfuse-scope.keep")
    .get().asFile

/**
 * Generates the per-scope keep rules as a proper task (inputs = scope flags,
 * output = the .keep file) instead of writing at configuration time.
 * Wired into preBuild so the file exists before any R8/lint task reads keepRules dirs.
 */
val generateScopeKeepRulesTask = tasks.register("generateScopeKeepRulesTask") {
    group = "verification"
    description = "Generates per-scope R8 keep rules from the enabled scopes."
    inputs.properties(
        SCOPE_KEEP_CLASSES.keys.associateWith { isScopeIncluded(it).toString() }
    )
    outputs.file(scopeKeepRulesFile)

    doLast {
        scopeKeepRulesFile.parentFile.mkdirs()
        scopeKeepRulesFile.writeText(generateScopeKeepRules())
        println(
            "[LuckyFuse Scope] keepRules scopes=${SCOPE_KEEP_CLASSES.keys.filter { isScopeIncluded(it) }.sorted()} " +
                "-> ${scopeKeepRulesFile.absolutePath}"
        )
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(generateScopeKeepRulesTask) }

// ═════════════════════════════════════════════════════════════════
// LuckyFuse Scope List Generator
//
// scope.list in src/main/resources is the full tracked list.
// The build overwrites the packaged META-INF/xposed/scope.list with enabled scopes.
// scope.list is a line-per-package list and does not support comments.
// BASE_SCOPE_PACKAGES must stay in sync with SpecPackages.kt.
// ═════════════════════════════════════════════════════════════════
val BASE_SCOPE_PACKAGES: Map<String, List<String>> = mapOf(
    // OPCameraPro host only; camera and gallery consume its runtime bundle.
    "opcamerapro" to listOf("com.tlsu.opluscamerapro"),
    "virtualtablet" to listOf("com.sunnysidesoft.VirtualTablet.lite"),
    // bbshow scope key covers the Bilibili mod gate.
    "bbshow" to listOf("tv.danmaku.bili"),
    "oshin" to listOf("com.suqi8.oshin")
)

fun generateScopeList(): String {
    val lines = mutableListOf<String>()
    BASE_SCOPE_PACKAGES.forEach { (scopeKey, packages) ->
        if (isScopeIncluded(scopeKey)) {
            lines.addAll(packages)
        }
    }
    val distinct = lines.distinct()
    // Return an empty string when no scope is enabled.
    return if (distinct.isEmpty()) "" else distinct.joinToString("\n") + "\n"
}

tasks.matching { it.name.startsWith("merge") && it.name.endsWith("JavaResource") }.configureEach {
    val dynamicScopeText = generateScopeList()
    // Invalidate the task when the scope list changes so doLast runs again.
    inputs.property("luckyfuseScopeList", dynamicScopeText)
    doLast {
        if (dynamicScopeText.isEmpty()) {
            println("[LuckyFuse Scope] WARN no scope enabled: scope.list is empty, LSPosed will not inject the module.")
        }
        val outputJars = outputs.files.asFileTree.files.filter { it.extension == "jar" }
        for (jarFile in outputJars) {
            // A failed injection must fail the build: silently shipping the template
            // scope.list would inject the wrong scope (or none) with no signal.
            runCatching {
                val uri = URI.create("jar:" + jarFile.toURI().toASCIIString())
                val env = mapOf("create" to "false")
                FileSystems.newFileSystem(uri, env).use { fs ->
                    val path = fs.getPath("META-INF/xposed/scope.list")
                    Files.write(path, dynamicScopeText.toByteArray(Charsets.UTF_8))
                }
                println(
                    "[LuckyFuse Scope] Injected dynamic scope.list into ${jarFile.name}: " +
                        dynamicScopeText.trim().replace("\n", ", ")
                )
            }.onFailure { t ->
                throw GradleException(
                    "[LuckyFuse Scope] failed to inject scope.list into ${jarFile.name}: ${t.message}",
                    t
                )
            }
        }
    }
}

// ═════════════════════════════════════════════════════════════════
// LuckyFuse Version
//
//  - debug   : versionCode = timestamp, versionName = fixed value (see defaultConfig)
//  - release : versionCode = yyMM + Major + Minor, versionName = yy.MM.Major.Minor
//              Example: 2610 + 0 + 8 -> versionCode 261008 / versionName 26.10.0.8
//
// Major / Minor come from ver_Major / ver_Minor in local.properties; -PverMajor= and
// -PverMinor= override them. Missing values default to "0".
// Keep Minor <= 9 so the concatenated versionCode keeps its digit count.
// ═════════════════════════════════════════════════════════════════
val versionProps = Properties()
if (localPropsFile.exists()) {
    runCatching { localPropsFile.inputStream().use { versionProps.load(it) } }
}
val vMajor = (project.findProperty("verMajor") ?: versionProps.getProperty("ver_Major") ?: "0").toString()
val vMinor = (project.findProperty("verMinor") ?: versionProps.getProperty("ver_Minor") ?: "0").toString()

// Version digits must stay single-digit so the concatenated code remains monotonic:
// yyMM + major + minor with minor > 9 would overflow into the next month's range.
require(vMajor.matches(Regex("""\d"""))) {
    "[LuckyFuse Version] ver_Major must be a single digit 0-9, got '$vMajor'"
}
require(vMinor.matches(Regex("""\d"""))) {
    "[LuckyFuse Version] ver_Minor must be a single digit 0-9, got '$vMinor'"
}

val dateTag    = SimpleDateFormat("yyMM").format(Date())
val dateDotTag = SimpleDateFormat("yy.MM").format(Date())

val releaseVersionCode = "${dateTag}${vMajor}${vMinor}".toInt()
val releaseVersionName = "${dateDotTag}.${vMajor}.${vMinor}"

// debug: versionCode uses a timestamp (seconds); versionName shares the release formula.
val debugVersionCode = (System.currentTimeMillis() / 1000).toInt()
val debugVersionName = releaseVersionName

println(
    "[LuckyFuse Version] release=$releaseVersionName($releaseVersionCode) | " +
        "debug=$debugVersionName($debugVersionCode)"
)

val releaseKeystorePath = System.getenv("KEYSTORE_FILE")?.trim()?.takeIf { it.isNotEmpty() }
val releaseKeystoreFile = releaseKeystorePath?.let { file(it) }
val releaseKeystorePassword = System.getenv("KEYSTORE_PASSWORD")
val releaseKeyAlias = System.getenv("KEY_ALIAS")
val releaseKeyPassword = System.getenv("KEY_PASSWORD")
val hasReleaseSigning = releaseKeystoreFile?.isFile == true &&
        !releaseKeystorePassword.isNullOrBlank() &&
        !releaseKeyAlias.isNullOrBlank() &&
        !releaseKeyPassword.isNullOrBlank()
if (hasReleaseSigning) {
    println("[LuckyFuse Signing] release signing enabled")
}

android {
    namespace = "io.github.ra1nify.luckyfuse"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.ra1nify.luckyfuse"
        minSdk = 29
        targetSdk = 37
        // Defaults; release values are set by androidComponents.onVariants below.
        versionCode = debugVersionCode
        versionName = debugVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            abiFilters += "arm64-v8a"
        }

        buildConfigField("boolean", "SCOPE_OPCAMERAPRO", scopeOPCamerapro.toString())
        buildConfigField("boolean", "SCOPE_VIRTUAL_TABLET", scopeVirtualTablet.toString())
        buildConfigField("boolean", "SCOPE_BBSHOW", scopeBbShow.toString())
        buildConfigField("boolean", "SCOPE_OSHIN", scopeOShin.toString())
    }

    signingConfigs {
        if (hasReleaseSigning) {
            val keystoreFile = requireNotNull(releaseKeystoreFile)
            val keystorePassword = requireNotNull(releaseKeystorePassword)
            val keystoreAlias = requireNotNull(releaseKeyAlias)
            val keystoreKeyPassword = requireNotNull(releaseKeyPassword)
            create("release") {
                storeFile = keystoreFile
                storePassword = keystorePassword
                keyAlias = keystoreAlias
                keyPassword = keystoreKeyPassword
            }
        }
    }

    buildTypes {
        release {
            optimization {
                enable = true
                keepRules {
                    // Keep the default Android platform keep rules (proguard-android-optimize equivalent).
                    includeDefault = true
                }
            }
            ndk {
                debugSymbolLevel = "NONE"
            }
            isDebuggable = false
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint {
        // BlockedPrivateApi stays enabled; the few intentional reflection sites carry
        // targeted @SuppressLint annotations instead of a blanket disable.
    }
    sourceSets {
        named("main") {
            keepRules.directories.add(scopeKeepRulesFile.parentFile.absolutePath)
        }
    }
}

// ═════════════════════════════════════════════════════════════════
// Set version values per build type.
// AGP 9 no longer supports versionCode / versionName on BuildType; use the Variant API.
// ═════════════════════════════════════════════════════════════════
androidComponents {
    onVariants { variant ->
        val isRelease = variant.buildType == "release"
        variant.outputs.forEach { output ->
            output.versionCode.set(if (isRelease) releaseVersionCode else debugVersionCode)
            output.versionName.set(if (isRelease) releaseVersionName else debugVersionName)
        }
    }
}

dependencies {
    compileOnly("io.github.libxposed:api:102.0.0")
    implementation("io.github.libxposed:service:102.0.0")
    implementation(project(":libs:dexkit"))
    implementation(project(":libs:shadowhook"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.adaptive)
    implementation(libs.androidx.compose.adaptive.layout)
    implementation(libs.androidx.compose.adaptive.navigation3)
    implementation(libs.androidx.compose.adaptive.navigationsuite)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    debugImplementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.core)
    implementation(libs.material.color.utilities)
    implementation(libs.material.kolor)
    testImplementation(libs.androidx.core)
    testImplementation(libs.androidx.junit)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.org.json)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.runner)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
