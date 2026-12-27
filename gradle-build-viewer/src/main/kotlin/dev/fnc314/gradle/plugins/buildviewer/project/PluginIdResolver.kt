package dev.fnc314.gradle.plugins.buildviewer.project

import java.io.File
import java.io.IOException
import java.net.JarURLConnection
import java.net.URL
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap
import java.util.jar.JarEntry
import java.util.jar.JarFile

/**
 * Resolves human-readable Gradle plugin IDs from `META-INF/gradle-plugins/<plugin-id>.properties`
 * descriptors with per-code-source and per-classloader caching to avoid repeated scanning.
 */
internal object PluginIdResolver {
  private const val DESCRIPTOR_PREFIX: String = "META-INF/gradle-plugins/"
  private const val DESCRIPTOR_SUFFIX: String = ".properties"
  private const val IMPL_CLASS_KEY: String = "implementation-class"

  private val codeSourceCache: ConcurrentHashMap<String, Map<String, List<String>>> = ConcurrentHashMap()
  private val classLoaderCache: ConcurrentHashMap<Int, Map<String, List<String>>> = ConcurrentHashMap()

  /**
   * Resolves all known plugin IDs corresponding to the given applied plugin [classes].
   *
   * @param classes Applied Gradle plugin runtime classes.
   * @return Distinct sorted plugin IDs discovered from plugin descriptors.
   */
  internal fun resolvePluginIds(classes: Collection<Class<*>>): List<String> = classes
    .flatMap { cls -> resolveForClass(cls) }
    .distinct()
    .sorted()

  /**
   * Normalizes a Gradle-decorated plugin class name to its underlying implementation class name.
   *
   * @param cls Runtime class of the applied plugin.
   * @return Normalized fully qualified class name.
   */
  internal fun normalizeImplementationClassName(cls: Class<*>): String {
    val rawName = cls.name
    return if (rawName.endsWith("_Decorated") && cls.superclass != null && cls.superclass != Any::class.java) {
      cls.superclass.name
    } else {
      rawName.removeSuffix("_Decorated").substringBefore("$\$Inject")
    }
  }

  private fun resolveForClass(cls: Class<*>): List<String> {
    val implName = normalizeImplementationClassName(cls)
    val location = runCatching { cls.protectionDomain?.codeSource?.location }.getOrNull()
    if (location != null) {
      val index =
        codeSourceCache.computeIfAbsent(location.toString()) {
          val file = runCatching { File(location.toURI()) }.getOrNull()
          if (file != null) readDescriptors(file) else emptyMap()
        }
      val direct = index[implName]
      if (!direct.isNullOrEmpty()) return direct
    }
    val loader = cls.classLoader ?: return emptyList()
    val loaderIndex =
      classLoaderCache.computeIfAbsent(System.identityHashCode(loader)) {
        readFromClassLoader(loader)
      }
    return loaderIndex[implName].orEmpty()
  }

  private fun readFromClassLoader(loader: ClassLoader): Map<String, List<String>> {
    val mapping = mutableMapOf<String, MutableList<String>>()
    val resources = runCatching { loader.getResources(DESCRIPTOR_PREFIX) }.getOrNull() ?: return emptyMap()
    while (resources.hasMoreElements()) {
      readFromResourceUrl(resources.nextElement(), mapping)
    }
    return mapping
  }

  private fun readFromResourceUrl(url: URL, mapping: MutableMap<String, MutableList<String>>) {
    when (url.protocol) {
      "file" -> {
        val dir = runCatching { File(url.toURI()) }.getOrNull() ?: return
        readDescriptorDirectory(dir, mapping)
      }

      "jar" -> {
        val conn = runCatching { url.openConnection() as? JarURLConnection }.getOrNull() ?: return
        val jarFile = runCatching { File(conn.jarFileURL.toURI()) }.getOrNull() ?: return
        readFromJar(jarFile, mapping)
      }

      else -> {
        // Unsupported URL protocol; skip best-effort.
      }
    }
  }

  private fun readDescriptors(codeSource: File): Map<String, List<String>> {
    val mapping = mutableMapOf<String, MutableList<String>>()
    if (codeSource.isFile && codeSource.extension.equals("jar", ignoreCase = true)) {
      readFromJar(codeSource, mapping)
    } else if (codeSource.isDirectory) {
      readDescriptorDirectory(File(codeSource, DESCRIPTOR_PREFIX), mapping)
    }
    return mapping
  }

  private fun readFromJar(jarFile: File, mapping: MutableMap<String, MutableList<String>>) {
    try {
      JarFile(jarFile).use { jar ->
        val entries = jar.entries()
        while (entries.hasMoreElements()) {
          readJarEntry(jar, entries.nextElement(), mapping)
        }
      }
    } catch (_: IOException) {
      // Unreadable JARs are skipped best-effort during descriptor discovery.
    }
  }

  private fun readJarEntry(
    jar: JarFile,
    entry: JarEntry,
    mapping: MutableMap<String, MutableList<String>>,
  ) {
    if (!entry.name.startsWith(DESCRIPTOR_PREFIX) || !entry.name.endsWith(DESCRIPTOR_SUFFIX)) return
    val pluginId = entry.name.removePrefix(DESCRIPTOR_PREFIX).removeSuffix(DESCRIPTOR_SUFFIX)
    val implClass = jar.getInputStream(entry).use { readImplementationClass(it.readBytes()) } ?: return
    mapping.getOrPut(implClass) { mutableListOf() }.add(pluginId)
  }

  private fun readDescriptorDirectory(descriptorDir: File, mapping: MutableMap<String, MutableList<String>>) {
    if (!descriptorDir.isDirectory) return
    descriptorDir
      .listFiles { file -> file.isFile && file.name.endsWith(DESCRIPTOR_SUFFIX) }
      .orEmpty()
      .forEach { file ->
        val pluginId = file.name.removeSuffix(DESCRIPTOR_SUFFIX)
        val implClass = runCatching { readImplementationClass(file.readBytes()) }.getOrNull()
        if (implClass != null) {
          mapping.getOrPut(implClass) { mutableListOf() }.add(pluginId)
        }
      }
  }

  private fun readImplementationClass(bytes: ByteArray): String? {
    val props = Properties()
    bytes.inputStream().use { props.load(it) }
    return props.getProperty(IMPL_CLASS_KEY)?.trim()?.takeIf { it.isNotEmpty() }
  }
}
