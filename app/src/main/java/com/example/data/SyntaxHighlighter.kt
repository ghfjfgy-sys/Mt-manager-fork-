package com.example.data

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import com.example.model.CodeLanguage
import com.example.ui.theme.DualDexColors

object SyntaxHighlighter {

    fun detectLanguage(fileName: String): CodeLanguage {
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "json" -> CodeLanguage.JSON
            "xml", "html", "htm", "svg", "xsd", "plist" -> CodeLanguage.XML
            "kt", "kts" -> CodeLanguage.KOTLIN
            "java", "groovy", "gradle" -> CodeLanguage.JAVA
            "smali" -> CodeLanguage.SMALI
            "sh", "bash", "zsh", "mk" -> CodeLanguage.SHELL
            "py" -> CodeLanguage.PYTHON
            "md", "markdown" -> CodeLanguage.MARKDOWN
            "properties", "prop", "ini", "cfg", "conf", "toml", "pro", "rc", "fstab", "env", "hosts", "default" -> CodeLanguage.PROPERTIES
            else -> {
                val lower = fileName.lowercase()
                when {
                    lower.endsWith(".prop") || lower == "build.prop" || lower == "hosts" || lower.startsWith("fstab") -> CodeLanguage.PROPERTIES
                    lower == "makefile" -> CodeLanguage.SHELL
                    else -> CodeLanguage.PLAIN
                }
            }
        }
    }

    private val kotlinKeywords = Regex(
        """\b(package|import|class|object|interface|fun|val|var|return|if|else|when|for|while|do|try|catch|finally|throw|data|sealed|enum|private|public|protected|internal|override|abstract|open|suspend|companion|true|false|null|this|super|is|as|in|break|continue)\b"""
    )
    private val javaKeywords = Regex(
        """\b(package|import|public|private|protected|class|interface|enum|extends|implements|static|final|void|return|new|if|else|switch|case|default|for|while|do|try|catch|finally|throw|throws|boolean|int|long|double|float|byte|char|short|true|false|null|this|super)\b"""
    )
    private val smaliKeywords = Regex(
        """(\.(class|super|source|implements|field|method|end|registers|locals|param|annotation|prologue|line|local|restart|catch)\b|\b(invoke-virtual|invoke-direct|invoke-static|invoke-interface|invoke-super|return-void|return-object|return|const-string|const|move-result-object|move-result|new-instance|iget-object|iput-object|sget-object|sput-object|if-eqz|if-nez|if-eq|if-ne|goto|check-cast|public|private|protected|static|final|constructor|synthetic)\b)"""
    )
    private val shellKeywords = Regex(
        """\b(if|then|else|elif|fi|for|in|do|done|while|case|esac|function|return|exit|export|echo|cd|ls|cp|mv|rm|mkdir|chmod|chown|grep|sed|awk|cat|find|local|set|unset|source)\b"""
    )
    private val pythonKeywords = Regex(
        """\b(def|class|import|from|as|return|if|elif|else|for|while|break|continue|pass|try|except|finally|raise|with|lambda|yield|True|False|None|and|or|not|in|is|self|async|await)\b"""
    )
    private val jsonKeyRegex = Regex(""""(?:\\.|[^"\\])*"(?=\s*:)""")
    private val stringDoubleRegex = Regex(""""(?:\\.|[^"\\])*"""")
    private val stringSingleRegex = Regex("""'(?:\\.|[^'\\])*'""")
    private val numberRegex = Regex("""\b(0x[0-9a-fA-F]+|\d+(\.\d+)?[fFLl]?)\b""")
    private val jsonBoolNullRegex = Regex("""\b(true|false|null)\b""")
    private val xmlTagRegex = Regex("""</?[\w:.-]+|/?>""")
    private val xmlAttrRegex = Regex("""\b[\w:.-]+(?=\s*=)""")
    private val xmlCommentRegex = Regex("""<!--[\s\S]*?-->""")
    private val cCommentRegex = Regex("""//[^\n]*|/\*[\s\S]*?\*/""")
    private val hashCommentRegex = Regex("""#[^\n]*""")
    private val mdHeadingRegex = Regex("""(?m)^#{1,6}\s+.*$""")
    private val propsKeyRegex = Regex("""(?m)^[\w.-]+(?=\s*[=:])""")

    fun highlight(text: String, language: CodeLanguage, colors: DualDexColors): AnnotatedString {
        // Avoid expensive regex scanning for extremely large files
        if (language == CodeLanguage.PLAIN || text.length > 45_000) {
            return AnnotatedString(text)
        }
        return buildAnnotatedString {
            append(text)
            fun applyRegex(regex: Regex, style: SpanStyle) {
                regex.findAll(text).forEach { match ->
                    addStyle(style, match.range.first, match.range.last + 1)
                }
            }

            when (language) {
                CodeLanguage.JSON -> {
                    applyRegex(numberRegex, SpanStyle(color = colors.syntaxNumber))
                    applyRegex(jsonBoolNullRegex, SpanStyle(color = colors.syntaxKeyword, fontWeight = FontWeight.Medium))
                    applyRegex(stringDoubleRegex, SpanStyle(color = colors.syntaxString))
                    applyRegex(jsonKeyRegex, SpanStyle(color = colors.syntaxAttr, fontWeight = FontWeight.Medium))
                }
                CodeLanguage.XML -> {
                    applyRegex(xmlTagRegex, SpanStyle(color = colors.syntaxTag, fontWeight = FontWeight.Medium))
                    applyRegex(xmlAttrRegex, SpanStyle(color = colors.syntaxAttr))
                    applyRegex(stringDoubleRegex, SpanStyle(color = colors.syntaxString))
                    applyRegex(xmlCommentRegex, SpanStyle(color = colors.syntaxComment))
                }
                CodeLanguage.KOTLIN -> {
                    applyRegex(numberRegex, SpanStyle(color = colors.syntaxNumber))
                    applyRegex(kotlinKeywords, SpanStyle(color = colors.syntaxKeyword, fontWeight = FontWeight.Medium))
                    applyRegex(stringDoubleRegex, SpanStyle(color = colors.syntaxString))
                    applyRegex(cCommentRegex, SpanStyle(color = colors.syntaxComment))
                }
                CodeLanguage.JAVA -> {
                    applyRegex(numberRegex, SpanStyle(color = colors.syntaxNumber))
                    applyRegex(javaKeywords, SpanStyle(color = colors.syntaxKeyword, fontWeight = FontWeight.Medium))
                    applyRegex(stringDoubleRegex, SpanStyle(color = colors.syntaxString))
                    applyRegex(cCommentRegex, SpanStyle(color = colors.syntaxComment))
                }
                CodeLanguage.SMALI -> {
                    applyRegex(numberRegex, SpanStyle(color = colors.syntaxNumber))
                    applyRegex(smaliKeywords, SpanStyle(color = colors.syntaxKeyword, fontWeight = FontWeight.Medium))
                    applyRegex(Regex("""L[\w/$]+;"""), SpanStyle(color = colors.syntaxTag))
                    applyRegex(Regex("""\b[vp]\d+\b"""), SpanStyle(color = colors.syntaxAttr))
                    applyRegex(stringDoubleRegex, SpanStyle(color = colors.syntaxString))
                    applyRegex(hashCommentRegex, SpanStyle(color = colors.syntaxComment))
                }
                CodeLanguage.SHELL -> {
                    applyRegex(numberRegex, SpanStyle(color = colors.syntaxNumber))
                    applyRegex(shellKeywords, SpanStyle(color = colors.syntaxKeyword, fontWeight = FontWeight.Medium))
                    applyRegex(stringDoubleRegex, SpanStyle(color = colors.syntaxString))
                    applyRegex(stringSingleRegex, SpanStyle(color = colors.syntaxString))
                    applyRegex(hashCommentRegex, SpanStyle(color = colors.syntaxComment))
                }
                CodeLanguage.PYTHON -> {
                    applyRegex(numberRegex, SpanStyle(color = colors.syntaxNumber))
                    applyRegex(pythonKeywords, SpanStyle(color = colors.syntaxKeyword, fontWeight = FontWeight.Medium))
                    applyRegex(stringDoubleRegex, SpanStyle(color = colors.syntaxString))
                    applyRegex(stringSingleRegex, SpanStyle(color = colors.syntaxString))
                    applyRegex(hashCommentRegex, SpanStyle(color = colors.syntaxComment))
                }
                CodeLanguage.MARKDOWN -> {
                    applyRegex(mdHeadingRegex, SpanStyle(color = colors.syntaxTag, fontWeight = FontWeight.Bold))
                    applyRegex(Regex("""`[^`]+`"""), SpanStyle(color = colors.syntaxString))
                    applyRegex(Regex("""\*\*[^*]+\*\*"""), SpanStyle(color = colors.syntaxKeyword, fontWeight = FontWeight.Bold))
                }
                CodeLanguage.PROPERTIES -> {
                    applyRegex(propsKeyRegex, SpanStyle(color = colors.syntaxAttr, fontWeight = FontWeight.Medium))
                    applyRegex(hashCommentRegex, SpanStyle(color = colors.syntaxComment))
                }
                CodeLanguage.PLAIN -> Unit
            }
        }
    }
}
