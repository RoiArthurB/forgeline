import sh.christian.ozone.api.generator.ApiReturnType

plugins {
    alias(libs.plugins.test.retry)
    alias(libs.plugins.forgeline.jvm.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ozone)
}

dependencies {
    api(projects.forge.common)
    api(libs.ktor.client.core)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.core)

    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.kotlinx.coroutines.test)
}

val calledMethods = listOf(
    "com.atproto.identity.resolveHandle",
    "com.atproto.repo.createRecord",
    "com.atproto.repo.deleteRecord",
    "com.atproto.repo.getRecord",
    "com.atproto.repo.listRecords",
    "com.atproto.repo.putRecord",
    "com.atproto.server.createSession",
    "com.atproto.server.getServiceAuth",
    "com.atproto.server.getSession",
    "com.atproto.server.refreshSession",
    "org.tangled.actor.getProfile",
    "org.tangled.actor.getTrending",
    "org.tangled.actor.searchActorsTypeahead",
    "org.tangled.ci.queryPipelines",
    "org.tangled.feed.countStars",
    "org.tangled.feed.getStar",
    "org.tangled.feed.getTimeline",
    "org.tangled.feed.listComments",
    "org.tangled.feed.listReactions",
    "org.tangled.feed.listStars",
    "org.tangled.feed.listStarsBy",
    "org.tangled.git.getBlame",
    "org.tangled.git.listCommits",
    "org.tangled.graph.countFollows",
    "org.tangled.graph.countFollowsBy",
    "org.tangled.graph.getFollow",
    "org.tangled.label.listDefinitions",
    "org.tangled.repo.countForks",
    "org.tangled.repo.countIssues",
    "org.tangled.repo.countPulls",
    "org.tangled.repo.countRepos",
    "org.tangled.repo.getRepoByRepoDid",
    "org.tangled.repo.listCollaborators",
    "org.tangled.repo.listIssues",
    "org.tangled.repo.listPulls",
    "org.tangled.repo.listRepos",
    "org.tangled.review.submitPatch",
    "org.tangled.search.query",
    "org.tangled.temp.git.getBlob",
    "org.tangled.temp.git.getBranch",
    "org.tangled.temp.git.getTree",
    "org.tangled.temp.git.listBranches",
    "org.tangled.temp.git.listCommits",
    "org.tangled.temp.git.listTags",
    "org.tangled.temp.repo.getRepoByName",
    "org.tangled.track.getTicketView",
    "sh.tangled.git.temp2.getDiff",
)

val lexiconSources = layout.projectDirectory.dir("lexicons")

fun lexiconFile(nsid: String): File = lexiconSources.file(nsid.replace('.', '/') + ".json").asFile

val neededLexicons: Set<String> = buildSet {
    val pending = ArrayDeque(calledMethods)
    val reference = Regex(""""refs?"\s*:\s*(\[[^\]]*]|"[^"]*")""")
    val quoted = Regex(""""([^"]+)"""")
    while (pending.isNotEmpty()) {
        val nsid = pending.removeFirst()
        if (!add(nsid)) continue
        val text = lexiconFile(nsid).takeIf { it.exists() }?.readText() ?: error("No lexicon for $nsid in lexicons/: run tools/specs/fetch.py")
        reference.findAll(text)
            .flatMap { quoted.findAll(it.groupValues[1]) }
            .map { it.groupValues[1].substringBefore('#') }
            .filter { it.isNotEmpty() }
            .forEach(pending::add)
    }
}

val preparedLexicons = layout.buildDirectory.dir("lexicons")

val prepareLexicons = tasks.register<Sync>("prepareLexicons") {
    from(lexiconSources) { include(neededLexicons.map { it.replace('.', '/') + ".json" }) }
    into(preparedLexicons)
    val output = preparedLexicons
    doLast {
        val root = output.get().asFile
        val files = root.walkTopDown().filter { it.extension == "json" }.toList()
        val documents = files.associateWith { groovy.json.JsonSlurper().parse(it) as MutableMap<String, Any?> }
        val strings = buildMap {
            for (document in documents.values) {
                val id = document["id"] as String
                for ((name, def) in document["defs"] as Map<String, Map<String, Any?>>) {
                    if (name != "main" && def["type"] == "string") put("$id#$name", def)
                }
            }
        }
        fun inline(node: Any?, id: String): Any? = when (node) {
            is Map<*, *> -> {
                val ref = (node["ref"] as? String)?.let { if (it.startsWith("#")) "$id$it" else it }
                if (node["type"] == "ref" && ref in strings) {
                    strings.getValue(ref!!) + node.filterKeys { it == "description" } as Map<String, Any?>
                } else {
                    node.mapValues { (key, value) -> if (key == "description" && value is String) value.replace("/*", "/\u2217") else inline(value, id) }
                }
            }
            is List<*> -> node.map { inline(it, id) }
            else -> node
        }
        val knownToo = mapOf("org.tangled.repo.listPulls" to mapOf("status" to listOf("completed")))
        for ((file, document) in documents) {
            val id = document["id"] as String
            val inlined = inline(document, id) as Map<String, Any?>
            val mended = knownToo[id]?.let { extra ->
                val defs = inlined["defs"] as Map<String, Map<String, Any?>>
                val main = defs.getValue("main")
                val parameters = main["parameters"] as Map<String, Any?>
                val properties = (parameters["properties"] as Map<String, Map<String, Any?>>).mapValues { (name, property) ->
                    val more = extra[name] ?: return@mapValues property
                    property + ("knownValues" to (property["knownValues"] as List<*>).plus(more).distinct())
                }
                inlined + ("defs" to defs + ("main" to main + ("parameters" to parameters + ("properties" to properties))))
            } ?: inlined
            if (mended != document) file.writeText(groovy.json.JsonOutput.toJson(mended))
        }
    }
}

lexicons {
    namespace.set("fr.arthurbrugiere.forgeline.forge.tangled.xrpc")
    defaults {
        generateUnknownsForSealedTypes.set(true)
        generateUnknownsForEnums.set(true)
    }
    generateApi("TangledIndexApi") {
        packageName.set("fr.arthurbrugiere.forgeline.forge.tangled.xrpc")
        exclude("""com\.atproto\..*""")
        withKtorImplementation("TangledIndex")
        returnType.set(ApiReturnType.Response)
    }
    generateApi("AtprotoApi") {
        packageName.set("fr.arthurbrugiere.forgeline.forge.tangled.xrpc")
        exclude("""(org|sh)\.tangled\..*""")
        withKtorImplementation("Atproto")
        returnType.set(ApiReturnType.Response)
    }
}

dependencies {
    lexicons(fileTree(preparedLexicons).builtBy(prepareLexicons))
}

testing {
    suites {
        register<JvmTestSuite>("liveTest") {
            useJUnit(libs.versions.junit)
            dependencies {
                implementation(project())
                implementation(libs.truth)
                implementation(libs.ktor.client.okhttp)
                implementation(libs.kotlinx.coroutines.core)
            }
            targets.all {
                testTask.configure {
                    outputs.upToDateWhen { false }
                    testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
                    extensions.configure<org.gradle.testretry.TestRetryTaskExtension> { maxRetries.set(2) }
                }
            }
        }
    }
}
