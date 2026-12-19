package com.example.data

import com.example.model.DiffLine
import com.example.model.DiffReport
import com.example.model.DiffType

object DiffEngine {

    /**
     * Computes a line-by-line LCS diff between two text documents.
     * Caps DP matrix size for huge files to prevent OOM while falling back gracefully.
     */
    fun diff(
        leftTitle: String,
        leftPath: String,
        leftContent: String,
        rightTitle: String,
        rightPath: String,
        rightContent: String
    ): DiffReport {
        val leftLines = leftContent.replace("\r\n", "\n").split("\n")
        val rightLines = rightContent.replace("\r\n", "\n").split("\n")

        val n = leftLines.size
        val m = rightLines.size
        val maxCells = 1_200_000L

        val result = mutableListOf<DiffLine>()
        if (n.toLong() * m.toLong() <= maxCells) {
            val dp = Array(n + 1) { IntArray(m + 1) }
            for (i in n - 1 downTo 0) {
                for (j in m - 1 downTo 0) {
                    dp[i][j] = if (leftLines[i] == rightLines[j]) {
                        dp[i + 1][j + 1] + 1
                    } else {
                        maxOf(dp[i + 1][j], dp[i][j + 1])
                    }
                }
            }
            var i = 0
            var j = 0
            while (i < n && j < m) {
                when {
                    leftLines[i] == rightLines[j] -> {
                        result.add(DiffLine(DiffType.SAME, i + 1, j + 1, leftLines[i]))
                        i++
                        j++
                    }
                    dp[i + 1][j] >= dp[i][j + 1] -> {
                        result.add(DiffLine(DiffType.REMOVED, i + 1, null, leftLines[i]))
                        i++
                    }
                    else -> {
                        result.add(DiffLine(DiffType.ADDED, null, j + 1, rightLines[j]))
                        j++
                    }
                }
            }
            while (i < n) {
                result.add(DiffLine(DiffType.REMOVED, i + 1, null, leftLines[i]))
                i++
            }
            while (j < m) {
                result.add(DiffLine(DiffType.ADDED, null, j + 1, rightLines[j]))
                j++
            }
        } else {
            // Fast index comparison fallback for very large files
            val maxLen = maxOf(n, m)
            for (idx in 0 until maxLen) {
                val l = leftLines.getOrNull(idx)
                val r = rightLines.getOrNull(idx)
                when {
                    l != null && r != null && l == r -> result.add(DiffLine(DiffType.SAME, idx + 1, idx + 1, l))
                    else -> {
                        if (l != null) result.add(DiffLine(DiffType.REMOVED, idx + 1, null, l))
                        if (r != null) result.add(DiffLine(DiffType.ADDED, null, idx + 1, r))
                    }
                }
            }
        }

        return DiffReport(
            leftTitle = leftTitle,
            rightTitle = rightTitle,
            leftPath = leftPath,
            rightPath = rightPath,
            lines = result,
            addedCount = result.count { it.type == DiffType.ADDED },
            removedCount = result.count { it.type == DiffType.REMOVED },
            unchangedCount = result.count { it.type == DiffType.SAME }
        )
    }
}
