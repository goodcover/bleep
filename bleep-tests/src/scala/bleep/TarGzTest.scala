package bleep

import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.matchers.should.Matchers

import java.io.{ByteArrayOutputStream, IOException}
import java.nio.file.{Files, Path}
import java.util.zip.GZIPOutputStream

class TarGzTest extends AnyFunSuite with Matchers {

  private def withTempDir(f: Path => Unit): Unit = {
    val dir = Files.createTempDirectory("bleep-targz-test-")
    try f(dir)
    finally internal.FileUtils.deleteDirectory(dir)
  }

  test("round-trips highly compressible entries larger than the compressed archive itself") {
    withTempDir { dir =>
      val src = dir.resolve("src")
      val dst = dir.resolve("dst")
      val payload = ("package com.example\nval line = \"repetitive zinc/generated source content\"\n" * 2048).getBytes("UTF-8")
      val file = src.resolve("generated-sources/gen/BigGenerated.scala")
      Files.createDirectories(file.getParent)
      Files.write(file, payload): Unit

      val archive = TarGz.pack(src, _ => true)
      assert(
        payload.length > archive.length * 10,
        s"expected uncompressed entry (${payload.length}B) to greatly exceed compressed archive (${archive.length}B)"
      )

      TarGz.unpack(archive, dst)
      Files.readAllBytes(dst.resolve("generated-sources/gen/BigGenerated.scala")) shouldBe payload
    }
  }

  test("round-trips empty archives with no matching entries") {
    withTempDir { dir =>
      val src = dir.resolve("src")
      val dst = dir.resolve("dst")
      Files.createDirectories(src)

      val archive = TarGz.pack(src, _ => false)
      TarGz.unpack(archive, dst)
      Files.isDirectory(dst) shouldBe true
    }
  }

  test("rejects a corrupted huge entry size without attempting a huge upfront allocation") {
    withTempDir { dir =>
      val bout = new ByteArrayOutputStream()
      val gz = new GZIPOutputStream(bout)
      val header = new Array[Byte](512)
      "classes/Huge.class".getBytes("UTF-8").copyToArray(header, 0): Unit
      // Declare 2 GiB entry size while only writing 512 bytes of payload.
      val bogusSize = String.format("%11o", 2L * 1024L * 1024L * 1024L).replace(' ', '0')
      bogusSize.getBytes("UTF-8").copyToArray(header, 124): Unit
      header(156) = '0'.toByte
      "ustar\u0000".getBytes("UTF-8").copyToArray(header, 257): Unit
      gz.write(header)
      gz.write(new Array[Byte](512))
      gz.close()

      val target = dir.resolve("target")
      intercept[IOException](TarGz.unpack(bout.toByteArray, target)): Unit
      Files.exists(target) shouldBe false
    }
  }
}
