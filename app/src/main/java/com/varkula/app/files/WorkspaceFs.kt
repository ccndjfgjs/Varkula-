package com.varkula.app.files

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import com.varkula.app.agent.safeFile
import java.io.File

/**
 * Рабочая папка агента: внутренняя папка приложения или папка проекта,
 * которую пользователь выбрал на устройстве (Storage Access Framework).
 */
interface WorkspaceFs {
    /** Файлы внутри [rel] (до четырёх уровней вложенности), пути относительно корня рабочей папки. */
    fun list(rel: String): List<String>
    fun read(rel: String): String?
    fun write(rel: String, text: String)
    fun delete(rel: String): Boolean
}

class FileWorkspace(private val root: File) : WorkspaceFs {
    override fun list(rel: String): List<String> {
        val r = root.canonicalFile
        return safeFile(root, rel).walkTopDown().maxDepth(4).filter { it.isFile }
            .map { it.relativeTo(r).path.replace(File.separatorChar, '/') }.toList()
    }

    override fun read(rel: String): String? =
        safeFile(root, rel).takeIf { it.isFile }?.readText()

    override fun write(rel: String, text: String) {
        val f = safeFile(root, rel)
        f.parentFile?.mkdirs()
        f.writeText(text)
    }

    override fun delete(rel: String): Boolean {
        val f = safeFile(root, rel)
        return f.isFile && f.delete()
    }
}

/** Папка, выбранная пользователем. Доступ сохраняется через takePersistableUriPermission. */
class TreeWorkspace(private val context: Context, private val treeUri: Uri) : WorkspaceFs {
    private val root: DocumentFile
        get() = DocumentFile.fromTreeUri(context, treeUri)
            ?: error("Папка проекта недоступна. Выберите её снова в настройках проекта")

    private fun parts(rel: String): List<String> {
        val p = rel.split('/', '\\').filter { it.isNotBlank() && it != "." }
        require(p.none { it == ".." }) { "Путь выходит за пределы рабочей папки" }
        return p
    }

    private fun find(rel: String): DocumentFile? {
        var cur: DocumentFile? = root
        for (p in parts(rel)) cur = cur?.findFile(p)
        return cur
    }

    override fun list(rel: String): List<String> {
        val start = find(rel)?.takeIf { it.isDirectory } ?: return emptyList()
        val out = mutableListOf<String>()
        fun walk(dir: DocumentFile, prefix: String, depth: Int) {
            if (depth > 4) return
            for (f in dir.listFiles()) {
                val name = f.name ?: continue
                val path = if (prefix.isEmpty()) name else "$prefix/$name"
                if (f.isDirectory) walk(f, path, depth + 1) else if (f.isFile) out += path
            }
        }
        walk(start, parts(rel).joinToString("/"), 1)
        return out
    }

    override fun read(rel: String): String? {
        val f = find(rel)?.takeIf { it.isFile } ?: return null
        return context.contentResolver.openInputStream(f.uri)?.bufferedReader()?.use { it.readText() }
    }

    override fun write(rel: String, text: String) {
        val p = parts(rel)
        require(p.isNotEmpty()) { "Не указано имя файла" }
        var dir: DocumentFile = root
        for (d in p.dropLast(1)) {
            dir = dir.findFile(d)?.takeIf { it.isDirectory }
                ?: dir.createDirectory(d)
                ?: error("Не удалось создать папку «$d»")
        }
        val name = p.last()
        val file = dir.findFile(name)
            ?: dir.createFile(mimeFor(name), name)
            ?: error("Не удалось создать файл «$name»")
        val out = context.contentResolver.openOutputStream(file.uri, "wt")
            ?: error("Файл «$name» недоступен для записи")
        out.use { it.write(text.toByteArray()) }
    }

    override fun delete(rel: String): Boolean {
        val f = find(rel)?.takeIf { it.isFile } ?: return false
        return f.delete()
    }

    private fun mimeFor(name: String): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
            ?: "application/octet-stream"
}
