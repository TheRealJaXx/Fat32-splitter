package com.example.ftp

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.net.InetSocketAddress
import java.net.Socket

internal data class FtpReply(
  val code: Int,
  val message: String,
) {
  val isPreliminaryPositive: Boolean
    get() = code in 100..199

  val isCompletePositive: Boolean
    get() = code in 200..299

  val isIntermediatePositive: Boolean
    get() = code in 300..399
}

/**
 * Pure Kotlin RFC 959 / 2428 / 3659 FTP client over standard TCP sockets.
 * Uses passive mode (EPSV -> PASV fallback) and binary mode (TYPE I) so router USB drives work
 * reliably behind Android NAT without external dependencies.
 */
class FtpDriveClient(
  private val config: FtpConnectionConfig,
  private val connectTimeoutMs: Int = 10_000,
  private val readTimeoutMs: Int = 25_000,
) : Closeable {

  private var controlSocket: Socket? = null
  private var reader: BufferedReader? = null
  private var writer: PrintWriter? = null

  @Synchronized
  fun connect() {
    if (controlSocket?.isConnected == true && controlSocket?.isClosed == false) return
    val host = config.normalizedHost
    if (host.isBlank()) throw IOException("Enter a router IP address or hostname")

    val socket = Socket()
    try {
      socket.connect(InetSocketAddress(host, config.normalizedPort), connectTimeoutMs)
      socket.soTimeout = readTimeoutMs
      controlSocket = socket
      reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
      writer = PrintWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8), false)

      val greeting = readReply()
      if (!greeting.isCompletePositive) {
        throw IOException("FTP server rejected connection (${greeting.code}): ${greeting.message}")
      }

      // Best-effort UTF-8 negotiation; many embedded routers ignore this and return 500/502.
      runCatching { sendCommand("OPTS UTF8 ON") }

      val userReply = sendCommand("USER ${config.effectiveUsername}")
      when {
        userReply.isCompletePositive -> Unit
        userReply.isIntermediatePositive -> {
          val passReply = sendCommand("PASS ${config.effectivePassword}")
          if (!passReply.isCompletePositive) {
            throw IOException("FTP login failed (${passReply.code}): ${passReply.message}")
          }
        }
        else -> throw IOException("FTP user rejected (${userReply.code}): ${userReply.message}")
      }

      val typeReply = sendCommand("TYPE I")
      if (!typeReply.isCompletePositive) {
        throw IOException("FTP binary mode failed (${typeReply.code}): ${typeReply.message}")
      }
    } catch (t: Throwable) {
      close()
      throw if (t is IOException) t else IOException(t.message ?: "FTP connection error", t)
    }
  }

  @Synchronized
  fun pwd(): String {
    ensureConnected()
    val reply = sendCommand("PWD")
    if (!reply.isCompletePositive) return "/"
    val firstQuote = reply.message.indexOf('"')
    val secondQuote = if (firstQuote >= 0) reply.message.indexOf('"', firstQuote + 1) else -1
    return if (firstQuote >= 0 && secondQuote > firstQuote) {
      FtpPathUtils.normalizePath(reply.message.substring(firstQuote + 1, secondQuote))
    } else {
      "/"
    }
  }

  @Synchronized
  fun directoryExists(path: String): Boolean {
    ensureConnected()
    val clean = FtpPathUtils.normalizePath(path)
    val reply = sendCommand("CWD $clean")
    return reply.isCompletePositive
  }

  @Synchronized
  fun ensureDirectory(path: String) {
    ensureConnected()
    val clean = FtpPathUtils.normalizePath(path)
    if (clean == "/") return
    if (sendCommand("CWD $clean").isCompletePositive) return

    var current = ""
    for (segment in clean.trim('/').split('/').filter { it.isNotBlank() }) {
      current = "$current/$segment"
      if (!sendCommand("CWD $current").isCompletePositive) {
        val mkdReply = sendCommand("MKD $current")
        if (!mkdReply.isCompletePositive && !sendCommand("CWD $current").isCompletePositive) {
          throw IOException("Failed to create FTP folder $current (${mkdReply.code}): ${mkdReply.message}")
        }
      }
    }
  }

  @Synchronized
  fun listDirectory(path: String): List<FtpRemoteEntry> {
    ensureConnected()
    val clean = FtpPathUtils.normalizePath(path)
    val cwdReply = sendCommand("CWD $clean")
    if (!cwdReply.isCompletePositive) {
      throw IOException("Cannot open FTP folder $clean (${cwdReply.code}): ${cwdReply.message}")
    }

    // Try modern MLSD first, then fall back cleanly to LIST.
    val mlsdLines = tryTransferListing("MLSD")
    if (mlsdLines != null) {
      return FtpListParser.parseMlsdLines(mlsdLines)
    }

    val listLines =
      tryTransferListing("LIST")
        ?: throw IOException("FTP directory listing failed for $clean")
    return FtpListParser.parseListLines(listLines)
  }

  @Synchronized
  fun readFileBytes(remotePath: String, maxBytes: Int = 16 * 1024 * 1024): ByteArray? {
    ensureConnected()
    val clean = FtpPathUtils.normalizePath(remotePath)
    val dataSocket = openPassiveDataSocket()
    try {
      val retrReply = sendCommand("RETR $clean")
      if (!retrReply.isPreliminaryPositive && !retrReply.isCompletePositive) {
        runCatching { dataSocket.close() }
        if (retrReply.code == 550 || retrReply.code == 450) return null
        throw IOException("FTP read failed for $clean (${retrReply.code}): ${retrReply.message}")
      }

      val bytes =
        dataSocket.getInputStream().use { input ->
          val out = ByteArrayOutputStream()
          val buf = ByteArray(16_384)
          var total = 0
          while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
              throw IOException("FTP file $clean exceeds $maxBytes byte read limit")
            }
            out.write(buf, 0, read)
          }
          out.toByteArray()
        }

      val doneReply = readReply()
      if (!doneReply.isCompletePositive) {
        throw IOException("FTP read incomplete for $clean (${doneReply.code}): ${doneReply.message}")
      }
      return bytes
    } catch (t: Throwable) {
      runCatching { dataSocket.close() }
      throw t
    }
  }

  /**
   * Peeks up to [maxBytes] from the head of a large remote file (for ISO9660 SYSTEM.CNF checks)
   * using a dedicated throwaway connection so closing early never desynchronizes the main session.
   */
  fun peekFilePrefix(remotePath: String, maxBytes: Int = 256 * 1024): ByteArray? {
    val clean = FtpPathUtils.normalizePath(remotePath)
    return FtpDriveClient(config, connectTimeoutMs, readTimeoutMs).use { helper ->
      helper.connect()
      val dataSocket = helper.openPassiveDataSocket()
      try {
        val retrReply = helper.sendCommand("RETR $clean")
        if (!retrReply.isPreliminaryPositive && !retrReply.isCompletePositive) {
          return@use null
        }
        val input = BufferedInputStream(dataSocket.getInputStream())
        val out = ByteArrayOutputStream(minOf(maxBytes, 65_536))
        val buf = ByteArray(8192)
        while (out.size() < maxBytes) {
          val remaining = maxBytes - out.size()
          val read = input.read(buf, 0, minOf(buf.size, remaining))
          if (read <= 0) break
          out.write(buf, 0, read)
        }
        out.toByteArray()
      } finally {
        runCatching { dataSocket.close() }
      }
    }
  }

  @Synchronized
  fun writeBytes(remotePath: String, bytes: ByteArray) {
    openUploadStream(remotePath).use { out ->
      out.write(bytes)
      out.flush()
    }
  }

  /**
   * Opens a passive binary upload stream (`STOR`). Closing the returned stream finalizes the data
   * socket and waits for the server's `226 Transfer complete` confirmation.
   */
  @Synchronized
  fun openUploadStream(remotePath: String): OutputStream {
    ensureConnected()
    val clean = FtpPathUtils.normalizePath(remotePath)
    val dataSocket = openPassiveDataSocket()
    try {
      val storReply = sendCommand("STOR $clean")
      if (!storReply.isPreliminaryPositive && !storReply.isCompletePositive) {
        runCatching { dataSocket.close() }
        throw IOException("FTP upload rejected for $clean (${storReply.code}): ${storReply.message}")
      }

      val buffered = BufferedOutputStream(dataSocket.getOutputStream(), 64 * 1024)
      return object : FilterOutputStream(buffered) {
        private var closed = false

        override fun write(b: ByteArray, off: Int, len: Int) {
          out.write(b, off, len)
        }

        override fun close() {
          if (closed) return
          closed = true
          var streamErr: Throwable? = null
          try {
            out.flush()
          } catch (t: Throwable) {
            streamErr = t
          }
          try {
            out.close()
          } catch (t: Throwable) {
            if (streamErr == null) streamErr = t
          }
          try {
            dataSocket.close()
          } catch (t: Throwable) {
            if (streamErr == null) streamErr = t
          }

          val completeReply = readReply()
          if (streamErr != null) {
            throw if (streamErr is IOException) streamErr else IOException(streamErr.message, streamErr)
          }
          if (!completeReply.isCompletePositive) {
            throw IOException(
              "FTP upload did not complete for $clean (${completeReply.code}): ${completeReply.message}"
            )
          }
        }
      }
    } catch (t: Throwable) {
      runCatching { dataSocket.close() }
      throw t
    }
  }

  @Synchronized
  fun deleteFile(remotePath: String): Boolean {
    ensureConnected()
    val clean = FtpPathUtils.normalizePath(remotePath)
    val reply = sendCommand("DELE $clean")
    return reply.isCompletePositive
  }

  private fun tryTransferListing(command: String): List<String>? {
    val dataSocket = openPassiveDataSocket()
    return try {
      val cmdReply = sendCommand(command)
      if (!cmdReply.isPreliminaryPositive && !cmdReply.isCompletePositive) {
        runCatching { dataSocket.close() }
        if (cmdReply.code in listOf(500, 502, 504)) {
          return null
        }
        throw IOException("FTP $command failed (${cmdReply.code}): ${cmdReply.message}")
      }

      val lines =
        BufferedReader(InputStreamReader(dataSocket.getInputStream(), Charsets.UTF_8)).use { dataReader ->
          val list = mutableListOf<String>()
          while (true) {
            val line = dataReader.readLine() ?: break
            list.add(line)
          }
          list
        }

      val doneReply = readReply()
      if (!doneReply.isCompletePositive) {
        throw IOException("FTP $command incomplete (${doneReply.code}): ${doneReply.message}")
      }
      lines
    } catch (t: Throwable) {
      runCatching { dataSocket.close() }
      if (t is IOException) throw t else throw IOException(t.message, t)
    }
  }

  private fun openPassiveDataSocket(): Socket {
    val epsvReply = sendCommand("EPSV")
    val port =
      if (epsvReply.code == 229) {
        FtpListParser.parseEpsvPort(epsvReply.message)
      } else {
        null
      } ?: run {
        val pasvReply = sendCommand("PASV")
        if (!pasvReply.isCompletePositive) {
          throw IOException("FTP passive mode failed (${pasvReply.code}): ${pasvReply.message}")
        }
        FtpListParser.parsePasvPort(pasvReply.message)
          ?: throw IOException("Could not parse FTP PASV response: ${pasvReply.message}")
      }

    // Always connect back to the router host IP so LAN NAT/router PASV replies never point at 0.0.0.0.
    val dataSocket = Socket()
    dataSocket.connect(InetSocketAddress(config.normalizedHost, port), connectTimeoutMs)
    dataSocket.soTimeout = readTimeoutMs
    return dataSocket
  }

  private fun sendCommand(command: String): FtpReply {
    val out = writer ?: throw IOException("FTP connection is closed")
    out.print("$command\r\n")
    out.flush()
    return readReply()
  }

  private fun readReply(): FtpReply {
    val input = reader ?: throw IOException("FTP connection is closed")
    val firstLine = input.readLine() ?: throw IOException("FTP server closed connection unexpectedly")
    if (firstLine.length < 3) {
      throw IOException("Invalid FTP server reply: $firstLine")
    }
    val code =
      firstLine.substring(0, 3).toIntOrNull()
        ?: throw IOException("Invalid FTP reply code: $firstLine")

    val builder = StringBuilder(firstLine.drop(4).trim())
    if (firstLine.length >= 4 && firstLine[3] == '-') {
      val endPrefix = "$code "
      while (true) {
        val next = input.readLine() ?: break
        if (next.startsWith(endPrefix)) {
          val tail = next.substring(endPrefix.length).trim()
          if (tail.isNotEmpty()) {
            if (builder.isNotEmpty()) builder.append('\n')
            builder.append(tail)
          }
          break
        } else {
          if (builder.isNotEmpty()) builder.append('\n')
          builder.append(next.trim())
        }
      }
    }
    return FtpReply(code = code, message = builder.toString())
  }

  private fun ensureConnected() {
    if (controlSocket == null || controlSocket?.isClosed == true || controlSocket?.isConnected != true) {
      connect()
    }
  }

  @Synchronized
  override fun close() {
    runCatching {
      if (controlSocket?.isConnected == true && controlSocket?.isClosed == false) {
        writer?.print("QUIT\r\n")
        writer?.flush()
      }
    }
    runCatching { reader?.close() }
    runCatching { writer?.close() }
    runCatching { controlSocket?.close() }
    reader = null
    writer = null
    controlSocket = null
  }
}

/**
 * Helper to peek ISO9660 Primary Volume Descriptor + SYSTEM.CNF directly from an InputStream
 * opened via FTP (reads sequentially in a single pass when root directory follows PVD).
 */
object FtpIsoMetadataHelper {
  fun parseSystemCnfFromPrefixBytes(prefixBytes: ByteArray): String? {
    val pvdOffset = 16 * 2048
    if (prefixBytes.size < pvdOffset + 2048) return null
    if (prefixBytes[pvdOffset] != 0x01.toByte() ||
      prefixBytes[pvdOffset + 1] != 'C'.code.toByte() ||
      prefixBytes[pvdOffset + 2] != 'D'.code.toByte() ||
      prefixBytes[pvdOffset + 3] != '0'.code.toByte() ||
      prefixBytes[pvdOffset + 4] != '0'.code.toByte() ||
      prefixBytes[pvdOffset + 5] != '1'.code.toByte()
    ) {
      return null
    }
    val rootLba = readUInt32Le(prefixBytes, pvdOffset + 158)
    val rootLen = readUInt32Le(prefixBytes, pvdOffset + 166).coerceIn(0L, 65_536L).toInt()
    val rootOffset = (rootLba * 2048L).toInt()
    if (rootOffset < 0 || rootLen <= 0 || rootOffset + rootLen > prefixBytes.size) return null

    val sysEntry = findIsoFile(prefixBytes, rootOffset, rootLen, "SYSTEM.CNF") ?: return null
    val sysOffset = (sysEntry.first * 2048L).toInt()
    val sysLen = sysEntry.second.coerceIn(1, 4096)
    if (sysOffset < 0 || sysOffset + sysLen > prefixBytes.size) return null
    val text = String(prefixBytes, sysOffset, sysLen, Charsets.US_ASCII)
    return com.example.engine.Ps2SmbBuilder.parseSystemCnfGameId(text)
  }

  private fun findIsoFile(buf: ByteArray, startOffset: Int, length: Int, targetName: String): Pair<Long, Int>? {
    var pos = startOffset
    val end = minOf(startOffset + length, buf.size)
    while (pos < end) {
      val recLen = buf[pos].toInt() and 0xFF
      if (recLen == 0) {
        val nextSector = (((pos - startOffset) / 2048) + 1) * 2048 + startOffset
        if (nextSector >= end) break
        pos = nextSector
        continue
      }
      if (pos + recLen > end || recLen < 34) break
      val flags = buf[pos + 25].toInt() and 0xFF
      val nameLen = buf[pos + 32].toInt() and 0xFF
      if ((flags and 0x02) == 0 && nameLen > 0 && pos + 33 + nameLen <= end) {
        val rawName = String(buf, pos + 33, nameLen, Charsets.US_ASCII)
        val cleanName = rawName.substringBefore(';')
        if (cleanName.equals(targetName, ignoreCase = true)) {
          val lba = readUInt32Le(buf, pos + 2)
          val size = readUInt32Le(buf, pos + 10).toInt()
          return lba to size
        }
      }
      pos += recLen
    }
    return null
  }

  private fun readUInt32Le(buf: ByteArray, offset: Int): Long =
    (buf[offset].toLong() and 0xFFL) or
      ((buf[offset + 1].toLong() and 0xFFL) shl 8) or
      ((buf[offset + 2].toLong() and 0xFFL) shl 16) or
      ((buf[offset + 3].toLong() and 0xFFL) shl 24)
}
