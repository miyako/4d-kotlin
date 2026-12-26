package io.github.miyako.fourd.codegen

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.security.MessageDigest
import javax.inject.Inject

class FourDCodegenPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val extension = project.extensions.create("fourDCodegen", FourDCodegenExtension::class.java)
        project.tasks.register("fourDGenerate", FourDGenerateTask::class.java) { task ->
            task.group = "fourd"
            task.description = "Generates typed Kotlin models and repositories from a 4D catalog snapshot."
            task.source.set(extension.catalogFile)
            task.outputDirectory.set(extension.outputDirectory)
            task.packageName.set(extension.packageName)
            task.generateDataClasses.set(extension.generateDataClasses)
            task.generateRepositories.set(extension.generateRepositories)
            task.generateFunctions.set(extension.generateFunctions)
            task.generateRelations.set(extension.generateRelations)
            task.generateDocumentation.set(extension.generateDocumentation)
        }
        project.tasks.register("fourDCheckCatalog", FourDCheckCatalogTask::class.java) { task ->
            task.group = "verification"
            task.description = "Reports breaking changes between the current catalog and a baseline snapshot."
            task.current.set(extension.catalogFile)
            task.baseline.set(extension.baselineFile)
        }
    }
}

open class FourDCodegenExtension @Inject constructor(objects: ObjectFactory) {
    val catalogFile: RegularFileProperty = objects.fileProperty()
    val baselineFile: RegularFileProperty = objects.fileProperty()
    val outputDirectory: DirectoryProperty = objects.directoryProperty()
    val packageName: Property<String> = objects.property(String::class.java)
    val generateDataClasses: Property<Boolean> = objects.property(Boolean::class.java).convention(true)
    val generateRepositories: Property<Boolean> = objects.property(Boolean::class.java).convention(true)
    val generateFunctions: Property<Boolean> = objects.property(Boolean::class.java).convention(true)
    val generateRelations: Property<Boolean> = objects.property(Boolean::class.java).convention(true)
    val generateDocumentation: Property<Boolean> = objects.property(Boolean::class.java).convention(true)
}

abstract class FourDGenerateTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val source: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:Input
    @get:Optional
    abstract val generateDataClasses: Property<Boolean>

    @get:Input
    @get:Optional
    abstract val generateRepositories: Property<Boolean>

    @get:Input
    @get:Optional
    abstract val generateFunctions: Property<Boolean>

    @get:Input
    @get:Optional
    abstract val generateRelations: Property<Boolean>

    @get:Input
    @get:Optional
    abstract val generateDocumentation: Property<Boolean>

    @TaskAction
    fun generate() {
        val bytes = source.get().asFile.readBytes()
        val catalog = io.github.miyako.fourd.orda.FourDCatalogParser.parseJson(bytes.decodeToString())
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val options = FourDCodegenOptions(
            generateDataClasses = generateDataClasses.orElse(true).get(),
            generateRepositories = generateRepositories.orElse(true).get(),
            generateFunctions = generateFunctions.orElse(true).get(),
            generateRelations = generateRelations.orElse(true).get(),
            generateDocumentation = generateDocumentation.orElse(true).get(),
        )
        val output = outputDirectory.get().asFile
        output.mkdirs()
        val files = FourDCodeGenerator.generate(catalog, packageName.get(), hash, options)
        for ((fileName, content) in files) {
            val target = output.resolve(fileName)
            if (!target.exists() || target.readText() != content) target.writeText(content)
        }
    }
}

abstract class FourDCheckCatalogTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val current: RegularFileProperty

    @get:InputFile
    @get:Optional
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val baseline: RegularFileProperty

    @TaskAction
    fun check() {
        val baselineFile = baseline.orNull?.asFile ?: return
        val currentCatalog = io.github.miyako.fourd.orda.FourDCatalogParser.parseJson(current.get().asFile.readText())
        val baselineCatalog = io.github.miyako.fourd.orda.FourDCatalogParser.parseJson(baselineFile.readText())
        val breaking = mutableListOf<String>()
        for ((name, before) in baselineCatalog.dataClasses) {
            val after = currentCatalog.dataClasses[name]
            if (after == null) {
                breaking += "DataClass '$name' was removed"
                continue
            }
            for ((attributeName, attribute) in before.attributes) {
                val currentAttribute = after.attributes[attributeName]
                if (currentAttribute == null) {
                    breaking += "Attribute '$name.$attributeName' was removed"
                } else if (currentAttribute.type != attribute.type) {
                    breaking += "Attribute '$name.$attributeName' changed type from ${attribute.type} to ${currentAttribute.type}"
                }
            }
        }
        if (breaking.isNotEmpty()) {
            throw GradleException("Breaking 4D catalog changes detected:\n" + breaking.joinToString("\n") { " - $it" })
        }
        logger.lifecycle("4D catalog is compatible with the baseline snapshot.")
    }
}
