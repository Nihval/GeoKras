package ru.geokras.lines

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

internal val Context.accountId:String?
    get()=profile.getString("active.account",null)?.takeIf{profile.contains("verifier.$it")}
internal val Context.favorites:Set<String>
    get()=accountId?.let{profile.getStringSet("saved.$it",emptySet())?.toSet()}.orEmpty()
internal fun Context.toggleFavorite(id:String){
    val key=accountId?:return
    val saved=favorites
    profile.edit().putStringSet("saved.$key",if(id in saved)saved-id else saved+id).apply()
}

internal object Accounts {
    private fun encode(bytes:ByteArray)=Base64.encodeToString(bytes,Base64.NO_WRAP)
    private fun derive(secret:CharArray,salt:ByteArray):ByteArray {
        val spec=PBEKeySpec(secret,salt,600000,256)
        return try{SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded}
        finally{spec.clearPassword()}
    }
    // Compute credentials off the UI thread. The caller activates the session on success.
    @Synchronized fun verify(ctx:Context,name:String,password:CharArray,create:Boolean,transfer:Boolean):String? {
        val key=name.trim().lowercase(Locale.ROOT)
        val prefs=ctx.profile
        val stored=prefs.getString("verifier.$key",null)
        if(create){
            if(stored!=null||key.isBlank()||password.size<8)return null
            val salt=ByteArray(16).also{SecureRandom().nextBytes(it)}
            val verifier=encode(salt)+":"+encode(derive(password,salt))
            val edit=prefs.edit().putString("verifier.$key",verifier).putString("display.$key",name)
            if(transfer && prefs.contains("favorites")){
                edit.putStringSet("saved.$key",prefs.getStringSet("favorites",emptySet()).orEmpty().toSet())
                    .remove("favorites")
            }
            return if(edit.commit())key else null
        }
        val parts=stored?.split(':')?:return null
        val actual=derive(password,Base64.decode(parts[0],Base64.NO_WRAP))
        return key.takeIf{MessageDigest.isEqual(actual,Base64.decode(parts[1],Base64.NO_WRAP))}
    }
}
