package io.github.miyako.fourd.codegen

import io.github.miyako.fourd.orda.FourDCatalogParser
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FourDCodeGeneratorTest {
    private val catalogJson = """
        {
          "dataClasses": {
            "Employees": {
              "attributes": {
                "__KEY": {"kind": "storage", "type": "string"},
                "__STAMP": {"kind": "storage", "type": "long"},
                "firstName": {"kind": "storage", "type": "string"},
                "lastName": {"kind": "storage", "type": "string"},
                "salary": {"kind": "storage", "type": "number"},
                "fullName": {"kind": "calculated", "type": "string"},
                "manager": {"kind": "relatedEntity", "type": "relatedEntity"}
              }
            }
          }
        }
    """.trimIndent()

    @Test
    fun generatesStableTypedModelsAndRepositories() {
        val catalog = FourDCatalogParser.parseJson(catalogJson)
        val first = FourDCodeGenerator.generate(catalog, "com.example.generated", "abc123")
        val second = FourDCodeGenerator.generate(catalog, "com.example.generated", "abc123")
        assertTrue(first == second, "generation must be deterministic")
        val models = first.getValue("FourDModels.kt")
        assertContains(models, "data class Employee")
        assertContains(models, "@SerialName(\"__KEY\")")
        assertContains(models, "@SerialName(\"fullName\")")
        assertContains(models, "@FourDReadOnly")
        assertContains(models, "Source schema SHA-256: abc123")
        assertFalse(models.contains("Generated at"))
        val repositories = first.getValue("FourDRepositories.kt")
        assertContains(repositories, "class EmployeesRepository")
        assertContains(repositories, "FourDEntitySelection")
        assertContains(repositories, "queryModels")
        assertContains(repositories, "fun FourDEntity.toEmployee()")
    }

    @Test
    fun generatedSourcesCompileAsAKotlinConsumer() {
        val catalog = FourDCatalogParser.parseJson(catalogJson)
        val files = FourDCodeGenerator.generate(catalog, "com.example.generated", "abc123")
        val directory = Files.createTempDirectory("fourd-generated-compile")
        val sourceDirectory = directory.resolve("src")
        val outputDirectory = directory.resolve("classes")
        Files.createDirectories(sourceDirectory)
        Files.createDirectories(outputDirectory)

        val sourceFiles = files.map { (name, source) ->
            val file = sourceDirectory.resolve(name)
            Files.writeString(file, source)
            file
        }

        val classpath = System.getProperty("java.class.path")
        val serializationPlugin = classpath.split(java.io.File.pathSeparator)
            .firstOrNull { it.contains("kotlin-serialization-compiler-plugin") }
        assertTrue(serializationPlugin != null, "The serialization compiler plugin must be on the test classpath")

        val diagnostics = ByteArrayOutputStream()
        val compiler = K2JVMCompiler()
        val exitCode = compiler.exec(
            PrintStream(diagnostics),
            "-no-stdlib",
            "-no-reflect",
            "-Xplugin=${serializationPlugin!!}",
            "-classpath",
            classpath,
            "-d",
            outputDirectory.toString(),
            *sourceFiles.map { it.toString() }.toTypedArray(),
        )

        assertEquals(
            ExitCode.OK,
            exitCode,
            "Generated sources failed to compile:\n${diagnostics.toString()}",
        )
        assertTrue(Files.exists(outputDirectory.resolve("com/example/generated/Employee.class")))
    }

    @Test
    fun optionsSuppressOutputsWithoutBreakingTheInfoFile() {
        val catalog = FourDCatalogParser.parseJson(catalogJson)
        val files = FourDCodeGenerator.generate(
            catalog,
            "com.example.generated",
            "abc",
            FourDCodegenOptions(generateRepositories = false),
        )
        assertFalse(files.containsKey("FourDRepositories.kt"))
        assertTrue(files.containsKey("FourDModels.kt"))
        assertContains(files.getValue("FourDCodegenInfo.kt"), "Employees")
    }
}
