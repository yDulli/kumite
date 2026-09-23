import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.util.zip.ZipFile

/**
 * Fails the build if the plugin jar contains classes outside [allowedPackage] (i.e. a shaded
 * dependency that was not relocated) or if the plugin descriptor is missing.
 */
abstract class VerifyPluginJar : DefaultTask() {

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val pluginJar: RegularFileProperty

    @get:Input
    abstract val allowedPackage: Property<String>

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun verify() {
        val prefix = allowedPackage.get().replace('.', '/') + "/"
        val foreign = mutableListOf<String>()
        var classes = 0
        var hasDescriptor = false
        ZipFile(pluginJar.get().asFile).use { zip ->
            for (entry in zip.entries()) {
                val name = entry.name
                if (name == "plugin.yml") hasDescriptor = true
                if (!name.endsWith(".class")) continue
                classes++
                val path = name.removePrefix("META-INF/versions/").let { if (it != name) it.substringAfter('/') else it }
                if (!path.startsWith(prefix) && path != "module-info.class") foreign += name
            }
        }
        if (!hasDescriptor) throw GradleException("plugin.yml is missing from ${pluginJar.get().asFile.name}")
        if (foreign.isNotEmpty()) {
            throw GradleException(
                "Plugin jar contains ${foreign.size} class(es) outside '$prefix'. Relocate shaded dependencies " +
                    "below '${allowedPackage.get()}.libs'. First offenders:\n  " + foreign.take(10).joinToString("\n  ")
            )
        }
        report.get().asFile.writeText("OK: $classes classes, all below $prefix\n")
    }
}
