package com.example.ftp

data class FtpConnectionConfig(
  val host: String,
  val port: Int = 21,
  val username: String = "anonymous",
  val password: String = "",
  val remotePath: String = "/",
  val anonymous: Boolean = false,
) {
  val effectiveUsername: String
    get() = if (anonymous || username.isBlank()) "anonymous" else username.trim()

  val effectivePassword: String
    get() = if (anonymous || username.isBlank()) "open2loader@local" else password

  val normalizedHost: String
    get() = host.trim().removePrefix("ftp://").substringBefore('/').substringBefore(':')

  val normalizedPort: Int
    get() = port.coerceIn(1, 65535)

  val normalizedPath: String
    get() = FtpPathUtils.normalizePath(remotePath)

  val cacheKey: String
    get() =
      "${normalizedHost}_${normalizedPort}_${normalizedPath}"
        .replace(Regex("""[^A-Za-z0-9._-]"""), "_")
        .take(80)
        .ifBlank { "default_ftp" }

  fun displayEndpoint(effectivePath: String = normalizedPath): String =
    "ftp://$normalizedHost:$normalizedPort$effectivePath"
}

data class FtpRemoteEntry(
  val name: String,
  val isDirectory: Boolean,
  val sizeBytes: Long,
)

object FtpPathUtils {
  fun normalizePath(raw: String): String {
    val trimmed = raw.trim().replace('\\', '/')
    if (trimmed.isEmpty() || trimmed == "/") return "/"
    val segments = trimmed.split('/').filter { it.isNotBlank() && it != "." }
    if (segments.isEmpty()) return "/"
    return "/" + segments.joinToString("/")
  }

  fun joinPath(base: String, child: String): String {
    val cleanBase = normalizePath(base)
    val cleanChild = child.trim().trim('/').replace('\\', '/')
    if (cleanChild.isEmpty()) return cleanBase
    return if (cleanBase == "/") "/$cleanChild" else "$cleanBase/$cleanChild"
  }

  fun parentPath(path: String): String {
    val clean = normalizePath(path)
    if (clean == "/") return "/"
    val lastSlash = clean.lastIndexOf('/')
    return if (lastSlash <= 0) "/" else clean.substring(0, lastSlash)
  }
}

object FtpListParser {

  private val pasvRegex = Regex("""\((\d+),(\d+),(\d+),(\d+),(\d+),(\d+)\)""")
  private val epsvRegex = Regex("""\(\|\|\|(\d+)\|\)""")
  private val unixListRegex =
    Regex(
      """^([dDlcbps-])([rwxstST-]{9})\s+\d+\s+\S+(?:\s+\S+)?\s+(\d+)\s+(?:[A-Za-z]{3}\s+\d{1,2}\s+(?:\d{2}:\d{2}|\d{4})|\d{4}-\d{2}-\d{2}\s+\d{2}:\d{2})\s+(.+)$"""
    )
  private val dosListRegex =
    Regex("""^\d{2}[-/]\d{2}[-/]\d{2,4}\s+\d{2}:\d{2}(?:AM|PM)?\s+(<DIR>|\d+)\s+(.+)$""", RegexOption.IGNORE_CASE)

  fun parseEpsvPort(replyLine: String): Int? {
    val port = epsvRegex.find(replyLine)?.groupValues?.get(1)?.toIntOrNull() ?: return null
    return port.takeIf { it in 1..65535 }
  }

  fun parsePasvPort(replyLine: String): Int? {
    val match = pasvRegex.find(replyLine) ?: return null
    val p1 = match.groupValues[5].toIntOrNull() ?: return null
    val p2 = match.groupValues[6].toIntOrNull() ?: return null
    val port = (p1 shl 8) or p2
    return port.takeIf { it in 1..65535 }
  }

  fun parseMlsdLines(lines: List<String>): List<FtpRemoteEntry> {
    val out = mutableListOf<FtpRemoteEntry>()
    for (rawLine in lines) {
      val line = rawLine.trimEnd('\r', '\n')
      if (line.isBlank()) continue
      val spaceIdx = line.indexOf(' ')
      if (spaceIdx <= 0 || spaceIdx >= line.lastIndex) continue
      val factsPart = line.substring(0, spaceIdx)
      val name = line.substring(spaceIdx + 1).trimStart()
      if (name == "." || name == ".." || name.isBlank()) continue

      var typeVal = ""
      var sizeVal = 0L
      for (fact in factsPart.split(';')) {
        val eq = fact.indexOf('=')
        if (eq <= 0) continue
        val key = fact.substring(0, eq).trim().lowercase()
        val value = fact.substring(eq + 1).trim()
        when (key) {
          "type" -> typeVal = value.lowercase()
          "size" -> sizeVal = value.toLongOrNull() ?: 0L
        }
      }
      if (typeVal == "cdir" || typeVal == "pdir") continue
      val isDir = typeVal == "dir"
      out.add(FtpRemoteEntry(name = name, isDirectory = isDir, sizeBytes = if (isDir) 0L else sizeVal))
    }
    return out
  }

  fun parseListLines(lines: List<String>): List<FtpRemoteEntry> {
    val out = mutableListOf<FtpRemoteEntry>()
    for (rawLine in lines) {
      val line = rawLine.trimEnd('\r', '\n')
      if (line.isBlank() || line.startsWith("total ", ignoreCase = true)) continue

      val unixMatch = unixListRegex.matchEntire(line)
      if (unixMatch != null) {
        val typeChar = unixMatch.groupValues[1][0]
        val sizeBytes = unixMatch.groupValues[3].toLongOrNull() ?: 0L
        val rawName = unixMatch.groupValues[4].trim()
        val cleanName =
          if (typeChar == 'l' || typeChar == 'L') rawName.substringBefore(" -> ").trim() else rawName
        if (cleanName == "." || cleanName == ".." || cleanName.isBlank()) continue
        val isDir = typeChar == 'd' || typeChar == 'D' || typeChar == 'l' || typeChar == 'L'
        out.add(FtpRemoteEntry(name = cleanName, isDirectory = isDir, sizeBytes = if (isDir) 0L else sizeBytes))
        continue
      }

      val dosMatch = dosListRegex.matchEntire(line)
      if (dosMatch != null) {
        val sizeOrDir = dosMatch.groupValues[1]
        val cleanName = dosMatch.groupValues[2].trim()
        if (cleanName == "." || cleanName == ".." || cleanName.isBlank()) continue
        val isDir = sizeOrDir.equals("<DIR>", ignoreCase = true)
        val sizeBytes = if (isDir) 0L else sizeOrDir.toLongOrNull() ?: 0L
        out.add(FtpRemoteEntry(name = cleanName, isDirectory = isDir, sizeBytes = sizeBytes))
      }
    }
    return out
  }
}
