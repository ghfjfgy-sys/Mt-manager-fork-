package com.example.data

enum class SmaliNodeKind { ENTRY, BLOCK, BRANCH, CALL, RETURN, THROW }

data class SmaliFlowNode(
    val id: Int,
    val title: String,
    val kind: SmaliNodeKind,
    val instructions: List<String>,
    val targets: List<Pair<Int, String>> // (targetNodeId, edgeLabel)
)

data class SmaliFlowChart(
    val methodName: String,
    val nodes: List<SmaliFlowNode>
)

/**
 * Lightweight Smali ↔ Java converter and basic-block Control Flow Graph (CFG) builder.
 * Handles common Android bytecode patterns (classes, fields, methods, consts, invokes,
 * arithmetic, branches, labels, returns, and throws).
 */
object SmaliToolkit {

    fun descriptorToJavaType(desc: String): String {
        val d = desc.trim()
        if (d.startsWith("[")) return "${descriptorToJavaType(d.substring(1))}[]"
        return when (d) {
            "V" -> "void"
            "Z" -> "boolean"
            "B" -> "byte"
            "S" -> "short"
            "C" -> "char"
            "I" -> "int"
            "J" -> "long"
            "F" -> "float"
            "D" -> "double"
            else -> if (d.startsWith("L") && d.endsWith(";")) {
                d.removePrefix("L").removeSuffix(";").replace('/', '.').substringAfterLast('.')
            } else d
        }
    }

    fun javaTypeToDescriptor(type: String): String {
        val t = type.trim()
        if (t.endsWith("[]")) return "[${javaTypeToDescriptor(t.removeSuffix("[]"))}"
        return when (t) {
            "void" -> "V"
            "boolean" -> "Z"
            "byte" -> "B"
            "short" -> "S"
            "char" -> "C"
            "int" -> "I"
            "long" -> "J"
            "float" -> "F"
            "double" -> "D"
            "String" -> "Ljava/lang/String;"
            "Object" -> "Ljava/lang/Object;"
            else -> if (t.contains('.')) "L${t.replace('.', '/')};" else "Ljava/lang/$t;"
        }
    }

    fun smaliToJava(smali: String): String {
        val lines = smali.lines()
        val sb = StringBuilder()
        var pkg = ""
        var classDecl = "public class Converted"
        var inMethod = false
        val regs = mutableMapOf<String, String>()
        var indent = "    "
        var pendingMoveTarget: String? = null
        var lastInvokeExpr: String? = null

        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue

            when {
                line.startsWith(".class ") -> {
                    val parts = line.split(Regex("\\s+"))
                    val desc = parts.lastOrNull() ?: "LConverted;"
                    val mods = parts.drop(1).dropLast(1).joinToString(" ").ifEmpty { "public" }
                    val fq = desc.removePrefix("L").removeSuffix(";")
                    if (fq.contains('/')) {
                        pkg = fq.substringBeforeLast('/').replace('/', '.')
                        classDecl = "$mods class ${fq.substringAfterLast('/')}"
                    } else {
                        classDecl = "$mods class $fq"
                    }
                    if (pkg.isNotEmpty()) sb.appendLine("package $pkg;\n")
                }
                line.startsWith(".super ") -> {
                    val sup = descriptorToJavaType(line.substringAfter(".super ").trim())
                    if (sup != "Object") classDecl += " extends $sup"
                    sb.appendLine("$classDecl {")
                }
                line.startsWith(".field ") -> {
                    val body = line.removePrefix(".field ").substringBefore('=').trim()
                    val init = if (line.contains('=')) " = ${line.substringAfter('=').trim()}" else ""
                    val parts = body.split(Regex("\\s+"))
                    val nameType = parts.last()
                    val mods = parts.dropLast(1).joinToString(" ")
                    val fName = nameType.substringBefore(':')
                    val fType = descriptorToJavaType(nameType.substringAfter(':'))
                    sb.appendLine("    $mods $fType $fName$init;")
                }
                line.startsWith(".method ") -> {
                    inMethod = true
                    regs.clear()
                    lastInvokeExpr = null
                    val body = line.removePrefix(".method ").trim()
                    val parts = body.split(Regex("\\s+"))
                    val sig = parts.last()
                    val mods = parts.dropLast(1).joinToString(" ")
                    val mName = sig.substringBefore('(')
                    val paramsRaw = sig.substringAfter('(').substringBefore(')')
                    val retType = descriptorToJavaType(sig.substringAfter(')'))
                    val params = parseMethodParams(paramsRaw).mapIndexed { idx, t ->
                        regs["p${idx + 1}"] = "arg$idx"
                        "$t arg$idx"
                    }.joinToString(", ")
                    regs["p0"] = "this"
                    sb.appendLine()
                    sb.appendLine("    $mods $retType $mName($params) {")
                }
                line.startsWith(".end method") -> {
                    if (inMethod) {
                        sb.appendLine("    }")
                        inMethod = false
                    }
                }
                !inMethod -> Unit
                line.startsWith(".") -> Unit
                line.startsWith(":") -> {
                    sb.appendLine("    $line // label")
                }
                line.startsWith("const-string") -> {
                    val reg = line.substringAfter(' ').substringBefore(',').trim()
                    val lit = line.substringAfter(',').trim()
                    regs[reg] = lit
                    sb.appendLine("$indent    var $reg = $lit;")
                }
                line.startsWith("const") -> {
                    val reg = line.substringAfter(' ').substringBefore(',').trim()
                    val lit = line.substringAfter(',').trim()
                    regs[reg] = lit
                    sb.appendLine("$indent    var $reg = $lit;")
                }
                line.startsWith("move-result") -> {
                    val reg = line.substringAfter(' ').trim()
                    val expr = lastInvokeExpr ?: "result"
                    regs[reg] = reg
                    sb.appendLine("$indent    var $reg = $expr;")
                    lastInvokeExpr = null
                    pendingMoveTarget = reg
                }
                line.startsWith("invoke-") -> {
                    val argsPart = line.substringAfter('{').substringBefore('}')
                    val argRegs = argsPart.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                    val target = line.substringAfter("},").trim()
                    val owner = descriptorToJavaType(target.substringBefore("->"))
                    val mName = target.substringAfter("->").substringBefore('(')
                    val retDesc = target.substringAfter(')')
                    val isStatic = line.startsWith("invoke-static")
                    val callExpr = if (isStatic) {
                        "$owner.$mName(${argRegs.joinToString(", ") { regs[it] ?: it }})"
                    } else {
                        val receiver = argRegs.firstOrNull()?.let { regs[it] ?: it } ?: "obj"
                        val callArgs = argRegs.drop(1).joinToString(", ") { regs[it] ?: it }
                        "$receiver.$mName($callArgs)"
                    }
                    if (retDesc == "V") {
                        sb.appendLine("$indent    $callExpr;")
                        lastInvokeExpr = null
                    } else {
                        lastInvokeExpr = callExpr
                    }
                }
                line.startsWith("iget") || line.startsWith("sget") -> {
                    val reg = line.substringAfter(' ').substringBefore(',').trim()
                    val field = line.substringAfterLast("->").substringBefore(':')
                    sb.appendLine("$indent    var $reg = $field;")
                    regs[reg] = reg
                }
                line.startsWith("iput") || line.startsWith("sput") -> {
                    val reg = line.substringAfter(' ').substringBefore(',').trim()
                    val field = line.substringAfterLast("->").substringBefore(':')
                    sb.appendLine("$indent    $field = ${regs[reg] ?: reg};")
                }
                line.startsWith("add-int") || line.startsWith("sub-int") || line.startsWith("mul-int") || line.startsWith("div-int") -> {
                    val op = when {
                        line.startsWith("add-int") -> "+"
                        line.startsWith("sub-int") -> "-"
                        line.startsWith("mul-int") -> "*"
                        else -> "/"
                    }
                    val parts = line.substringAfter(' ').split(',').map { it.trim() }
                    if (parts.size >= 3) {
                        sb.appendLine("$indent    var ${parts[0]} = ${parts[1]} $op ${parts[2]};")
                    } else if (parts.size == 2) {
                        sb.appendLine("$indent    ${parts[0]} $op= ${parts[1]};")
                    }
                }
                line.startsWith("if-") -> {
                    val op = line.substringBefore(' ')
                    val args = line.substringAfter(' ').split(',').map { it.trim() }
                    val label = args.lastOrNull() ?: ":cond"
                    val cond = when (op) {
                        "if-eqz" -> "${args.firstOrNull()} == 0"
                        "if-nez" -> "${args.firstOrNull()} != 0"
                        "if-eq" -> "${args.getOrNull(0)} == ${args.getOrNull(1)}"
                        "if-ne" -> "${args.getOrNull(0)} != ${args.getOrNull(1)}"
                        "if-lt" -> "${args.getOrNull(0)} < ${args.getOrNull(1)}"
                        "if-le" -> "${args.getOrNull(0)} <= ${args.getOrNull(1)}"
                        "if-gt" -> "${args.getOrNull(0)} > ${args.getOrNull(1)}"
                        "if-ge" -> "${args.getOrNull(0)} >= ${args.getOrNull(1)}"
                        else -> line
                    }
                    sb.appendLine("$indent    if ($cond) goto $label;")
                }
                line.startsWith("goto") -> {
                    sb.appendLine("$indent    // ${line}")
                }
                line.startsWith("return-void") -> {
                    sb.appendLine("$indent    return;")
                }
                line.startsWith("return") -> {
                    val reg = line.substringAfter(' ').trim()
                    sb.appendLine("$indent    return ${regs[reg] ?: reg};")
                }
                line.startsWith("throw ") -> {
                    val reg = line.substringAfter(' ').trim()
                    sb.appendLine("$indent    throw ${regs[reg] ?: reg};")
                }
                else -> {
                    if (pendingMoveTarget != null) pendingMoveTarget = null
                    sb.appendLine("$indent    // $line")
                }
            }
        }
        sb.appendLine("}")
        return sb.toString().trim()
    }

    fun javaToSmali(javaCode: String): String {
        val sb = StringBuilder()
        val lines = javaCode.lines()
        var pkg = ""
        var classDesc = "LConverted;"
        var inMethod = false
        var localIndex = 0
        val varMap = mutableMapOf<String, String>()
        var labelSeq = 0

        for (raw in lines) {
            val line = raw.trim().removeSuffix(";")
            if (line.isEmpty() || line.startsWith("//") || line.startsWith("import ")) continue

            when {
                line.startsWith("package ") -> {
                    pkg = line.removePrefix("package ").trim().replace('.', '/')
                }
                Regex("""\bclass\s+(\w+)""").containsMatchIn(line) -> {
                    val name = Regex("""\bclass\s+(\w+)""").find(line)!!.groupValues[1]
                    classDesc = if (pkg.isNotEmpty()) "L$pkg/$name;" else "L$name;"
                    val superName = Regex("""\bextends\s+(\w+)""").find(line)?.groupValues?.get(1)
                    val superDesc = if (superName != null) javaTypeToDescriptor(superName) else "Ljava/lang/Object;"
                    sb.appendLine(".class public $classDesc")
                    sb.appendLine(".super $superDesc")
                    sb.appendLine(".source \"$name.java\"\n")
                }
                !inMethod && Regex("""^(public|private|protected)?\s*(static\s+)?([\w\[\]]+)\s+(\w+)\s*\(([^)]*)\)\s*\{?$""").matches(line) -> {
                    val m = Regex("""^(public|private|protected)?\s*(static\s+)?([\w\[\]]+)\s+(\w+)\s*\(([^)]*)\)\s*\{?$""").matchEntire(line)!!
                    val vis = m.groupValues[1].ifEmpty { "public" }
                    val isStatic = m.groupValues[2].isNotBlank()
                    val retDesc = javaTypeToDescriptor(m.groupValues[3])
                    val mName = m.groupValues[4]
                    val paramsRaw = m.groupValues[5].trim()
                    varMap.clear()
                    localIndex = 0
                    val paramDescs = if (paramsRaw.isEmpty()) "" else paramsRaw.split(',').mapIndexed { i, p ->
                        val parts = p.trim().split(Regex("\\s+"))
                        val pType = javaTypeToDescriptor(parts.first())
                        val pName = parts.last()
                        varMap[pName] = if (isStatic) "p$i" else "p${i + 1}"
                        pType
                    }.joinToString("")
                    val staticKw = if (isStatic) "static " else ""
                    sb.appendLine(".method $vis $staticKw$mName($paramDescs)$retDesc")
                    sb.appendLine("    .registers 6\n")
                    inMethod = true
                }
                line == "}" && inMethod -> {
                    sb.appendLine(".end method\n")
                    inMethod = false
                }
                inMethod && line.startsWith("if ") || line.startsWith("if(") -> {
                    val cond = line.substringAfter('(').substringBeforeLast(')')
                    val lbl = ":cond_${labelSeq++}"
                    sb.appendLine("    # if ($cond)")
                    sb.appendLine("    if-eqz v0, $lbl")
                    sb.appendLine("    $lbl")
                }
                inMethod && line.startsWith("return") -> {
                    val expr = line.removePrefix("return").trim()
                    when {
                        expr.isEmpty() -> sb.appendLine("    return-void")
                        expr.startsWith("\"") && expr.endsWith("\"") -> {
                            sb.appendLine("    const-string v0, $expr")
                            sb.appendLine("    return-object v0")
                        }
                        expr.toIntOrNull() != null -> {
                            val n = expr.toInt()
                            val op = if (n in -8..7) "const/4" else "const/16"
                            sb.appendLine("    $op v0, 0x${n.toString(16)}")
                            sb.appendLine("    return v0")
                        }
                        expr == "true" || expr == "false" -> {
                            sb.appendLine("    const/4 v0, ${if (expr == "true") "0x1" else "0x0"}")
                            sb.appendLine("    return v0")
                        }
                        else -> {
                            val reg = varMap[expr] ?: "v0"
                            sb.appendLine("    return-object $reg")
                        }
                    }
                }
                inMethod && Regex("""^(String|int|boolean|var|long|float|double)\s+(\w+)\s*=\s*(.+)$""").matches(line) -> {
                    val m = Regex("""^(String|int|boolean|var|long|float|double)\s+(\w+)\s*=\s*(.+)$""").matchEntire(line)!!
                    val name = m.groupValues[2]
                    val rhs = m.groupValues[3].trim()
                    val reg = "v${localIndex++}"
                    varMap[name] = reg
                    when {
                        rhs.startsWith("\"") -> sb.appendLine("    const-string $reg, $rhs")
                        rhs.toIntOrNull() != null -> {
                            val n = rhs.toInt()
                            val op = if (n in -8..7) "const/4" else "const/16"
                            sb.appendLine("    $op $reg, 0x${n.toString(16)}")
                        }
                        rhs == "true" || rhs == "false" -> {
                            sb.appendLine("    const/4 $reg, ${if (rhs == "true") "0x1" else "0x0"}")
                        }
                        Regex("""^(\w+)\s*([+\-*/])\s*(\w+)$""").matches(rhs) -> {
                            val am = Regex("""^(\w+)\s*([+\-*/])\s*(\w+)$""").matchEntire(rhs)!!
                            val a = varMap[am.groupValues[1]] ?: am.groupValues[1]
                            val b = varMap[am.groupValues[3]] ?: am.groupValues[3]
                            val op = when (am.groupValues[2]) {
                                "+" -> "add-int"
                                "-" -> "sub-int"
                                "*" -> "mul-int"
                                else -> "div-int"
                            }
                            sb.appendLine("    $op $reg, $a, $b")
                        }
                        else -> sb.appendLine("    # $line")
                    }
                }
                inMethod && line != "{" -> {
                    sb.appendLine("    # $line")
                }
            }
        }
        if (inMethod) sb.appendLine(".end method")
        return sb.toString().trim()
    }

    fun buildFlowChart(smali: String): SmaliFlowChart {
        val lines = smali.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        val methodHeader = lines.firstOrNull { it.startsWith(".method ") }
            ?.removePrefix(".method ")?.substringAfterLast(' ') ?: "method()"

        val body = lines.filterNot {
            it.startsWith(".class") || it.startsWith(".super") || it.startsWith(".source") ||
                it.startsWith(".method") || it.startsWith(".end method") ||
                it.startsWith(".registers") || it.startsWith(".locals") || it.startsWith(".line")
        }

        // Split body into basic blocks
        val rawBlocks = mutableListOf<Pair<String, MutableList<String>>>()
        var currentLabel = "ENTRY"
        var currentIns = mutableListOf<String>()

        fun flush() {
            if (currentIns.isNotEmpty() || currentLabel == "ENTRY") {
                rawBlocks.add(currentLabel to currentIns)
            }
            currentIns = mutableListOf()
        }

        for (ins in body) {
            if (ins.startsWith(":")) {
                flush()
                currentLabel = ins
            } else {
                currentIns.add(ins)
                if (ins.startsWith("if-") || ins.startsWith("goto") || ins.startsWith("return") || ins.startsWith("throw ")) {
                    flush()
                    currentLabel = "BB_${rawBlocks.size}"
                }
            }
        }
        flush()

        val labelToId = mutableMapOf<String, Int>()
        rawBlocks.forEachIndexed { idx, (lbl, _) -> labelToId[lbl] = idx }

        val nodes = rawBlocks.mapIndexed { idx, (lbl, insList) ->
            val last = insList.lastOrNull().orEmpty()
            val kind = when {
                idx == 0 && lbl == "ENTRY" -> SmaliNodeKind.ENTRY
                last.startsWith("if-") -> SmaliNodeKind.BRANCH
                last.startsWith("return") -> SmaliNodeKind.RETURN
                last.startsWith("throw ") -> SmaliNodeKind.THROW
                insList.any { it.startsWith("invoke-") } -> SmaliNodeKind.CALL
                else -> SmaliNodeKind.BLOCK
            }
            val targets = mutableListOf<Pair<Int, String>>()
            when {
                last.startsWith("if-") -> {
                    val targetLbl = last.substringAfterLast(',').trim()
                    labelToId[targetLbl]?.let { targets.add(it to "true") }
                    if (idx + 1 < rawBlocks.size) targets.add((idx + 1) to "false")
                }
                last.startsWith("goto") -> {
                    val targetLbl = last.substringAfter(' ').trim()
                    labelToId[targetLbl]?.let { targets.add(it to "goto") }
                }
                last.startsWith("return") || last.startsWith("throw ") -> Unit
                else -> {
                    if (idx + 1 < rawBlocks.size) targets.add((idx + 1) to "next")
                }
            }
            SmaliFlowNode(
                id = idx,
                title = lbl,
                kind = kind,
                instructions = insList.ifEmpty { listOf("(entry)") },
                targets = targets
            )
        }
        return SmaliFlowChart(methodHeader, nodes)
    }

    private fun parseMethodParams(raw: String): List<String> {
        val list = mutableListOf<String>()
        var i = 0
        while (i < raw.length) {
            when (raw[i]) {
                '[' -> {
                    val start = i
                    while (i < raw.length && raw[i] == '[') i++
                    if (i < raw.length && raw[i] == 'L') {
                        val end = raw.indexOf(';', i)
                        i = if (end != -1) end + 1 else raw.length
                    } else if (i < raw.length) i++
                    list.add(descriptorToJavaType(raw.substring(start, i)))
                }
                'L' -> {
                    val end = raw.indexOf(';', i)
                    val desc = if (end != -1) raw.substring(i, end + 1) else raw.substring(i)
                    i = if (end != -1) end + 1 else raw.length
                    list.add(descriptorToJavaType(desc))
                }
                else -> {
                    list.add(descriptorToJavaType(raw[i].toString()))
                    i++
                }
            }
        }
        return list
    }

    val SAMPLE_SMALI = """
        .class public Lcom/example/Demo;
        .super Ljava/lang/Object;
        .source "Demo.java"

        .method public static checkCode(Ljava/lang/String;)I
            .registers 4

            const-string v0, "EUX"
            invoke-virtual {p0, v0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
            move-result v1
            if-eqz v1, :cond_other
            const/4 v2, 0x1
            return v2

            :cond_other
            const/4 v2, 0x0
            return v2
        .end method
    """.trimIndent()
}
