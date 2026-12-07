package com.example.format

object MbrWriter {

  private const val PARTITION_TABLE_OFFSET = 0x1BE

  fun inspectPartitionScheme(sector0: ByteArray, sector1: ByteArray?): PartitionScheme {
    if (sector1 != null && sector1.size >= 8) {
      val efiSig = String(sector1, 0, 8, Charsets.US_ASCII)
      if (efiSig == "EFI PART") return PartitionScheme.GPT
    }

    if (sector0.size < 512) return PartitionScheme.UNKNOWN
    val sig0 = sector0[510].toInt() and 0xFF
    val sig1 = sector0[511].toInt() and 0xFF
    if (sig0 != 0x55 || sig1 != 0xAA) return PartitionScheme.RAW_OR_EMPTY

    var hasPartition = false
    for (slot in 0 until 4) {
      val entryOffset = PARTITION_TABLE_OFFSET + slot * 16
      val type = sector0[entryOffset + 4].toInt() and 0xFF
      val sectorCount = LittleEndian.getU32(sector0, entryOffset + 12)
      if (type == 0xEE && sectorCount > 0L) return PartitionScheme.GPT
      if (type != 0x00 && sectorCount > 0L) hasPartition = true
    }
    return if (hasPartition) PartitionScheme.MBR else PartitionScheme.RAW_OR_EMPTY
  }
}
