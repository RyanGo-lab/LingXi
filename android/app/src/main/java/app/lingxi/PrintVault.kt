package app.lingxi

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.*

internal class PrintVault(app:Lingxi){
    private val prefs=app.getSharedPreferences("privatePrint",0)
    private val alias="lingxi.acoustid.1"
    val enabled get()=prefs.getBoolean("enabled",false)
    val saved get()=prefs.contains("data")
    private fun secret():SecretKey{
        val store=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        (store.getKey(alias,null) as? SecretKey)?.let{return it}
        return KeyGenerator.getInstance("AES","AndroidKeyStore").apply{
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes("GCM").setEncryptionPaddings("NoPadding").build())
        }.generateKey()
    }
    suspend fun save(keys:PrintKeys)=withContext(Dispatchers.IO){
        val c=Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE,secret())
        require(c.iv.size==12)
        val bytes=c.iv+c.doFinal((keys.client+"\n"+keys.user).toByteArray())
        check(prefs.edit().putString("data",Base64.encodeToString(bytes,Base64.NO_WRAP)).putBoolean("enabled",true).commit())
    }
    suspend fun read():PrintKeys?=withContext(Dispatchers.IO){
        if(!saved)return@withContext null
        runCatching{
            val bytes=Base64.decode(prefs.getString("data",""),Base64.NO_WRAP)
            val c=Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE,secret(),GCMParameterSpec(128,bytes,0,12))
            val s=String(c.doFinal(bytes,12,bytes.size-12),Charsets.UTF_8)
            PrintKeys(s.substringBefore('\n'),s.substringAfter('\n'))
        }.getOrNull()
    }
    fun enable(on:Boolean){prefs.edit().putBoolean("enabled",on).apply()}
    fun clear(){prefs.edit().clear().apply()}
}
