package com.example

import com.example.engine.Ps2SmbBuilder
import com.example.ftp.FtpConnectionConfig
import com.example.ftp.FtpDriveClient
import com.example.ftp.FtpIsoMetadataHelper
import com.example.ftp.FtpListParser
import com.example.ftp.FtpPathUtils
import com.example.ftp.Ps2FtpLibraryManager
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FtpDriveClientTest {

  @Test
  fun pathNormalizationJoinAndParentWork() {
    assertEquals("/", FtpPathUtils.normalizePath(""))
    assertEquals("/", FtpPathUtils.normalizePath("///"))
    assertEquals("/sda1/PS2SMB", FtpPathUtils.normalizePath("sda1\\PS2SMB/"))
    assertEquals("/sda1/PS2SMB/DVD", FtpPathUtils.joinPath("/sda1/PS2SMB", "DVD"))
    assertEquals("/DVD", FtpPathUtils.joinPath("/", "DVD"))
    assertEquals("/sda1", FtpPathUtils.parentPath("/sda1/PS2SMB"))
    assertEquals("/", FtpPathUtils.parentPath("/sda1"))
    assertEquals("/", FtpPathUtils.parentPath("/"))

    val config =
      FtpConnectionConfig(
        host = "ftp://192.168.1.1:2121/share",
        port = 2121,
        username = "",
        anonymous = false,
        remotePath = "/usb1/PS2SMB",
      )
    assertEquals("192.168.1.1", config.normalizedHost)
    assertEquals("anonymous", config.effectiveUsername)
    assertEquals("ftp://192.168.1.1:2121/usb1/PS2SMB", config.displayEndpoint())
  }

  @Test
  fun listParserParsesEpsvPasvMlsdUnixAndDosResponses() {
    assertEquals(41234, FtpListParser.parseEpsvPort("Entering Extended Passive Mode (|||41234|)"))
    assertEquals(50001, FtpListParser.parsePasvPort("227 Entering Passive Mode (192,168,1,1,195,81)."))
    assertNull(FtpListParser.parsePasvPort("227 Invalid"))

    val mlsd =
      FtpListParser.parseMlsdLines(
        listOf(
          "type=cdir;modify=20250101000000; .",
          "type=pdir;modify=20250101000000; ..",
          "type=dir;modify=20250101000000; DVD",
          "type=file;size=4096; ul.cfg",
        )
      )
    assertEquals(2, mlsd.size)
    assertTrue(mlsd[0].isDirectory)
    assertEquals("DVD", mlsd[0].name)
    assertFalse(mlsd[1].isDirectory)
    assertEquals(4096L, mlsd[1].sizeBytes)

    val unixAndDos =
      FtpListParser.parseListLines(
        listOf(
          "total 128",
          "drwxr-xr-x 2 root root 4096 Jan 10 12:00 ART",
          "drwxr-xr-x 2 root 0 Jan 10 12:00 DVD",
          "-rw-r--r-- 1 router users 1073741824 Jan 10 12:00 ul.DEAD1234.SLUS_203.12.00",
          "01-10-25  08:30PM       <DIR>          CD",
          "01-10-25  08:31PM                 2048 ul.cfg",
        )
      )
    assertEquals(listOf("ART", "DVD", "ul.DEAD1234.SLUS_203.12.00", "CD", "ul.cfg"), unixAndDos.map { it.name })
    assertTrue(unixAndDos[0].isDirectory)
    assertTrue(unixAndDos[1].isDirectory)
    assertFalse(unixAndDos[2].isDirectory)
    assertEquals(1073741824L, unixAndDos[2].sizeBytes)
    assertTrue(unixAndDos[3].isDirectory)
    assertEquals(2048L, unixAndDos[4].sizeBytes)
  }

  @Test
  fun isoMetadataHelperExtractsGameIdFromInMemoryIsoPrefix() {
    // 20 sectors = 40 KiB synthetic ISO9660 image with PVD at LBA 16, Root Dir at LBA 17, SYSTEM.CNF at LBA 18
    val isoBytes = ByteArray(20 * 2048)
    val pvd = 16 * 2048
    isoBytes[pvd] = 0x01
    "CD001".toByteArray(Charsets.US_ASCII).copyInto(isoBytes, destinationOffset = pvd + 1)
    writeUInt32Le(isoBytes, pvd + 158, 17L) // root LBA
    writeUInt32Le(isoBytes, pvd + 166, 2048L) // root len

    val root = 17 * 2048
    val sysContent = "BOOT2 = cdrom0:\\SLUS_203.12;1\r\nVER = 1.00\r\nVMODE = NTSC\r\n".toByteArray(Charsets.US_ASCII)
    val nameBytes = "SYSTEM.CNF;1".toByteArray(Charsets.US_ASCII)
    val recLen = 33 + nameBytes.size + (if ((33 + nameBytes.size) % 2 == 1) 1 else 0)
    isoBytes[root] = recLen.toByte()
    writeUInt32Le(isoBytes, root + 2, 18L) // SYSTEM.CNF LBA
    writeUInt32Le(isoBytes, root + 10, sysContent.size.toLong())
    isoBytes[root + 25] = 0x00 // file
    isoBytes[root + 32] = nameBytes.size.toByte()
    nameBytes.copyInto(isoBytes, destinationOffset = root + 33)

    sysContent.copyInto(isoBytes, destinationOffset = 18 * 2048)

    assertEquals("SLUS_203.12", FtpIsoMetadataHelper.parseSystemCnfFromPrefixBytes(isoBytes))
  }

  @Test
  fun loopbackFtpServerSupportsBrowseReadWriteDeleteAndOplFolderCreation() = runBlocking {
    val server = MiniLoopbackFtpServer()
    server.directories.add("/sda1")
    server.directories.add("/sda1/PS2SMB")
    server.directories.add("/sda1/PS2SMB/DVD")
    server.files["/sda1/PS2SMB/DVD/SLUS_203.12.Okami.iso"] = ByteArray(4096) { 0x42 }
    server.start()

    try {
      val config =
        FtpConnectionConfig(
          host = "127.0.0.1",
          port = server.port,
          username = "admin",
          password = "secret",
          remotePath = "/sda1/PS2SMB",
          anonymous = false,
        )

      FtpDriveClient(config, connectTimeoutMs = 3_000, readTimeoutMs = 5_000).use { client ->
        client.connect()
        assertEquals("/", client.pwd())
        val entries = client.listDirectory("/sda1/PS2SMB")
        assertTrue(entries.any { it.name == "DVD" && it.isDirectory })

        val readBack = client.readFileBytes("/sda1/PS2SMB/DVD/SLUS_203.12.Okami.iso")
        assertNotNull(readBack)
        assertEquals(4096, readBack!!.size)

        val payload = "TEST_UL_CFG_DATA".toByteArray(Charsets.UTF_8)
        client.writeBytes("/sda1/PS2SMB/ul.cfg", payload)
        assertArrayEquals(payload, client.readFileBytes("/sda1/PS2SMB/ul.cfg"))

        assertTrue(client.deleteFile("/sda1/PS2SMB/ul.cfg"))
        assertNull(client.readFileBytes("/sda1/PS2SMB/ul.cfg"))
      }

      val created = Ps2FtpLibraryManager.createOplFolders(config, "/sda1/PS2SMB")
      assertTrue(created.contains("CD"))
      assertTrue(created.contains("ART"))
      assertFalse(created.contains("DVD"))
      assertTrue(server.directories.contains("/sda1/PS2SMB/${Ps2SmbBuilder.UL_CFG_FILE_NAME}".substringBeforeLast('/') + "/ART"))
    } finally {
      server.close()
    }
  }

  private fun writeUInt32Le(buf: ByteArray, offset: Int, value: Long) {
    buf[offset] = (value and 0xFF).toByte()
    buf[offset + 1] = ((value ushr 8) and 0xFF).toByte()
    buf[offset + 2] = ((value ushr 16) and 0xFF).toByte()
    buf[offset + 3] = ((value ushr 24) and 0xFF).toByte()
  }

  private class MiniLoopbackFtpServer : AutoCloseable {
    private val serverSocket = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
    private val executor = Executors.newCachedThreadPool()
    val directories: MutableSet<String> = ConcurrentHashMap.newKeySet<String>().apply { add("/") }
    val files = ConcurrentHashMap<String, ByteArray>()

    val port: Int
      get() = serverSocket.localPort

    fun start() {
      executor.submit {
        while (!serverSocket.isClosed) {
          val sock = runCatching { serverSocket.accept() }.getOrNull() ?: break
          executor.submit { handleClient(sock) }
        }
      }
    }

    private fun handleClient(control: java.net.Socket) {
      control.use {
        val reader = BufferedReader(InputStreamReader(control.getInputStream(), Charsets.UTF_8))
        val writer = PrintWriter(OutputStreamWriter(control.getOutputStream(), Charsets.UTF_8), true)
        var cwd = "/"
        var pasvServer: ServerSocket? = null

        writer.print("220 MiniLoopbackFTP Ready\r\n")
        writer.flush()

        while (true) {
          val line = reader.readLine() ?: break
          val space = line.indexOf(' ')
          val cmd = (if (space > 0) line.substring(0, space) else line).uppercase()
          val arg = if (space > 0) line.substring(space + 1).trim() else ""

          when (cmd) {
            "OPTS" -> writer.print("200 UTF8 enabled\r\n")
            "USER" -> writer.print("331 Password required\r\n")
            "PASS" -> writer.print("230 Login OK\r\n")
            "TYPE" -> writer.print("200 Binary mode\r\n")
            "PWD" -> writer.print("257 \"$cwd\" is current directory\r\n")
            "CWD" -> {
              val target = resolve(cwd, arg)
              if (target in directories) {
                cwd = target
                writer.print("250 Directory changed\r\n")
              } else {
                writer.print("550 Directory not found\r\n")
              }
            }
            "MKD" -> {
              val target = resolve(cwd, arg)
              directories.add(target)
              writer.print("257 \"$target\" created\r\n")
            }
            "EPSV" -> writer.print("502 EPSV unsupported\r\n")
            "PASV" -> {
              runCatching { pasvServer?.close() }
              val ds = ServerSocket(0, 2, InetAddress.getByName("127.0.0.1"))
              pasvServer = ds
              val p1 = ds.localPort ushr 8
              val p2 = ds.localPort and 0xFF
              writer.print("227 Entering Passive Mode (127,0,0,1,$p1,$p2).\r\n")
            }
            "MLSD" -> writer.print("502 MLSD unsupported\r\n")
            "LIST" -> {
              val ds = pasvServer
              if (ds == null) {
                writer.print("425 Use PASV first\r\n")
              } else {
                writer.print("150 Opening listing\r\n")
                writer.flush()
                ds.accept().use { dataSock ->
                  val listingOut = PrintWriter(OutputStreamWriter(dataSock.getOutputStream(), Charsets.UTF_8), true)
                  val prefix = if (cwd == "/") "/" else "$cwd/"
                  val childDirs =
                    directories
                      .filter { it != "/" && it.startsWith(prefix) && '/' !in it.removePrefix(prefix) }
                      .map { it.removePrefix(prefix) }
                  val childFiles =
                    files.entries
                      .filter { it.key.startsWith(prefix) && '/' !in it.key.removePrefix(prefix) }
                      .map { it.key.removePrefix(prefix) to it.value.size }
                  for (d in childDirs) {
                    listingOut.print("drwxr-xr-x 2 root root 4096 Jan 10 12:00 $d\r\n")
                  }
                  for ((f, sz) in childFiles) {
                    listingOut.print("-rw-r--r-- 1 root root $sz Jan 10 12:00 $f\r\n")
                  }
                  listingOut.flush()
                }
                ds.close()
                pasvServer = null
                writer.print("226 Listing complete\r\n")
              }
            }
            "RETR" -> {
              val path = resolve(cwd, arg)
              val bytes = files[path]
              val ds = pasvServer
              if (bytes == null || ds == null) {
                writer.print("550 File not found\r\n")
              } else {
                writer.print("150 Opening binary download\r\n")
                writer.flush()
                ds.accept().use { dataSock ->
                  dataSock.getOutputStream().write(bytes)
                  dataSock.getOutputStream().flush()
                }
                ds.close()
                pasvServer = null
                writer.print("226 Transfer complete\r\n")
              }
            }
            "STOR" -> {
              val path = resolve(cwd, arg)
              val ds = pasvServer
              if (ds == null) {
                writer.print("425 Use PASV first\r\n")
              } else {
                writer.print("150 Opening binary upload\r\n")
                writer.flush()
                val uploaded = ds.accept().use { dataSock -> dataSock.getInputStream().readBytes() }
                files[path] = uploaded
                ds.close()
                pasvServer = null
                writer.print("226 Transfer complete\r\n")
              }
            }
            "DELE" -> {
              val path = resolve(cwd, arg)
              if (files.remove(path) != null) {
                writer.print("250 Deleted\r\n")
              } else {
                writer.print("550 Not found\r\n")
              }
            }
            "QUIT" -> {
              writer.print("221 Bye\r\n")
              writer.flush()
              runCatching { pasvServer?.close() }
              break
            }
            else -> writer.print("502 Command unsupported\r\n")
          }
          writer.flush()
        }
        runCatching { pasvServer?.close() }
      }
    }

    private fun resolve(cwd: String, arg: String): String =
      if (arg.startsWith("/")) FtpPathUtils.normalizePath(arg)
      else FtpPathUtils.joinPath(cwd, arg)

    override fun close() {
      runCatching { serverSocket.close() }
      executor.shutdownNow()
    }
  }
}
