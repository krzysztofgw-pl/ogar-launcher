package com.kgwlabs.ogar.drawer

import android.util.AtomicFile
import android.util.Log
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** A small JSON file written atomically, so an interrupted write keeps the previous version. */
class JsonStore<T>(private val file: File, private val serializer: KSerializer<T>, private val default: T) {
    private val atomicFile = AtomicFile(file)
    private val json = Json { ignoreUnknownKeys = true }

    fun read(): T = try {
        json.decodeFromString(serializer, atomicFile.readFully().decodeToString())
    } catch (_: FileNotFoundException) {
        default
    } catch (e: SerializationException) {
        // Keep the damaged file so that the layout can be recovered.
        Log.e("Ogar", "Cannot read ${file.name}", e)
        file.copyTo(File(file.path + ".damaged"), overwrite = true)
        default
    }

    @Throws(IOException::class)
    fun write(value: T) {
        val stream = atomicFile.startWrite()
        try {
            stream.write(json.encodeToString(serializer, value).encodeToByteArray())
            atomicFile.finishWrite(stream)
        } catch (e: IOException) {
            atomicFile.failWrite(stream)
            throw e
        }
    }
}
