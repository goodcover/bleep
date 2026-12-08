package bleep

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import java.security.MessageDigest

/** Computes a platform-independent JDK fingerprint from `<javaHome>/release`.
  *
  * A build using `jvm: { name: system }` (common in Nix shells and enterprise toolchains) has the literal string `"system"` as its JVM name, which does not
  * change across JDK upgrades. Hashing only the OS- and architecture-independent version fields from the JDK's `release` file invalidates cache entries when
  * the JDK changes while still allowing macOS and Linux machines pinned to the same JDK release to share remote-cache entries.
  */
object PortableJdkFingerprint {
  val PortableKeys: Vector[String] =
    Vector("GRAALVM_VERSION", "IMPLEMENTOR", "JAVA_RUNTIME_VERSION", "JAVA_VERSION", "JAVA_VERSION_DATE")

  private val portableKeySet: Set[String] = PortableKeys.toSet

  def fromJavaHome(javaHome: Path): String = {
    val release = javaHome.resolve("release")
    if (!Files.isRegularFile(release))
      throw new BleepException.Text(s"Missing JDK release file at $release (required to compute a content digest for `jvm: system`)")
    fromReleaseText(Files.readString(release, StandardCharsets.UTF_8))
  }

  def fromReleaseText(releaseText: String): String = {
    val values = releaseText.linesIterator.foldLeft(Map.empty[String, String]) { (acc, raw) =>
      val line = raw.trim
      if (line.isEmpty || line.startsWith("#")) acc
      else {
        val sep = line.indexOf('=')
        if (sep < 0) acc
        else {
          val key = line.substring(0, sep).trim
          if (portableKeySet.contains(key))
            acc.updated(key, line.substring(sep + 1).trim)
          else acc
        }
      }
    }
    if (!values.contains("JAVA_VERSION") && !values.contains("JAVA_RUNTIME_VERSION"))
      throw new BleepException.Text("JDK release file is missing JAVA_VERSION and JAVA_RUNTIME_VERSION")
    val canonical = PortableKeys
      .flatMap(key => values.get(key).map(value => s"$key=$value\n"))
      .mkString
    val digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8))
    Checksums.byteArrayToHexString(digest)
  }
}
