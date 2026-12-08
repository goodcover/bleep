package bleep.analysis

import bleep.internal.FileUtils

import java.nio.file.Path

/** Portable path normalization shared between project resolution (`ResolveProjects`) and Zinc analysis serialization (`PortableAnalysisMappers`).
  *
  * Expresses build-dir, Coursier-cache, JDK, and local-Ivy paths using machine-independent marker prefixes (`${BASE}`, `${LIB}`, `${JDK}`, `${IVY}`), and
  * collapses Coursier's resolver-specific cache layout (`http(s)/[user@]host[:port]/<repo-prefix>/<coords>`) to canonical `${LIB}/maven/<coords>` so two
  * machines with different checkout locations or Maven mirrors agree on both classpath order and Zinc analysis entries.
  */
object PortablePaths {
  val BaseMarker = "${BASE}"
  val LibMarker = "${LIB}"
  val JdkMarker = "${JDK}"
  val IvyMarker = "${IVY}"

  val allMarkers: List[String] = List(BaseMarker, LibMarker, JdkMarker, IvyMarker)

  lazy val coursierCacheDir: Path =
    coursier.cache.CacheDefaults.location.toPath.toAbsolutePath.normalize()

  lazy val jdkDir: Path =
    Path.of(System.getProperty("java.home")).toAbsolutePath.normalize()

  lazy val ivyLocalDir: Path =
    FileUtils.Home.resolve(".ivy2").resolve("local").toAbsolutePath.normalize()

  private val SingleSegmentRepoPrefixes: Set[String] = Set(
    "maven2",
    "maven",
    "maven-all",
    "private",
    "releases",
    "snapshots",
    "repo",
    "public",
    "central",
    "maven-public",
    "maven-releases",
    "maven-snapshots"
  )

  /** Normalize a Coursier-cache-relative path so artifacts fetched from different resolver URLs or credentials (e.g. public HTTPS vs in-cluster HTTP, or Maven
    * Central vs a proxy aggregate) share one canonical identifier.
    */
  def normalizeCoursierRelPath(rel: String): String =
    if (rel.startsWith("maven/")) rel
    else {
      val parts = rel.split('/')
      if (parts.length >= 3 && (parts(0) == "http" || parts(0) == "https")) {
        val rest = parts.drop(2) // drop scheme and [user@]host[:port]
        val coords =
          if (rest.length > 5 && rest(0) == "service" && rest(1) == "local" && rest(2) == "repositories" && rest(4) == "content")
            rest.drop(5)
          else if (rest.length > 3 && rest(0) == "content" && (rest(1) == "repositories" || rest(1) == "groups"))
            rest.drop(3)
          else if (rest.length > 2 && (rest(0) == "repository" || rest(0) == "artifactory" || rest(0) == "scalasbt"))
            rest.drop(2)
          else if (rest.length > 1 && SingleSegmentRepoPrefixes.contains(rest(0)))
            rest.drop(1)
          else rest
        "maven/" + coords.mkString("/")
      } else rel
    }

  /** Compute a machine- and mirror-independent canonical string key for `path` relative to `buildDir` and the standard local cache roots. */
  def canonicalKey(path: Path, buildDir: Path): String = {
    val abs = path.toAbsolutePath.normalize()
    val bd = buildDir.toAbsolutePath.normalize()
    if (abs.startsWith(bd)) {
      val rel = bd.relativize(abs).toString.replace('\\', '/')
      if (rel.isEmpty) BaseMarker else s"$BaseMarker/$rel"
    } else if (abs.startsWith(coursierCacheDir)) {
      val rel = coursierCacheDir.relativize(abs).toString.replace('\\', '/')
      if (rel.isEmpty) LibMarker else s"$LibMarker/${normalizeCoursierRelPath(rel)}"
    } else if (abs.startsWith(jdkDir)) {
      val rel = jdkDir.relativize(abs).toString.replace('\\', '/')
      if (rel.isEmpty) JdkMarker else s"$JdkMarker/$rel"
    } else if (abs.startsWith(ivyLocalDir)) {
      val rel = ivyLocalDir.relativize(abs).toString.replace('\\', '/')
      if (rel.isEmpty) IvyMarker else s"$IvyMarker/$rel"
    } else {
      abs.toString.replace('\\', '/')
    }
  }
}
