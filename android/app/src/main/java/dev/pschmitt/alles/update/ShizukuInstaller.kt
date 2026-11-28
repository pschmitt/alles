package dev.pschmitt.alles.update

import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.IInterface
import android.os.Process
import java.io.File
import java.lang.reflect.InvocationTargetException
import org.lsposed.hiddenapibypass.HiddenApiBypass
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper

// Binder session pattern adapted from Stricknani’s Shizuku installer.
internal class ShizukuInstaller(private val context: Context) {
    fun install(file: File, resultSender: IntentSender) {
        check(Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
            "Shizuku permission is required"
        }
        HiddenApiBypass.addHiddenApiExemptions("Landroid/content/pm/")
        val installerBinder = privilegedBinder(packageInstallerService())
        val iInstaller = asInterface("android.content.pm.IPackageInstaller", installerBinder)
        val packageInstaller = newPackageInstaller(iInstaller)

        val params =
            PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(file.length())
                if (android.os.Build.VERSION.SDK_INT >= 31) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
            }
        val sessionId = packageInstaller.createSession(params)
        try {
            // IPackageInstaller.openSession(id) -> IPackageInstallerSession; the session only
            // answers its owner (shell), so its binder is wrapped as well.
            val iSession = call(iInstaller, "openSession", sessionId)
            val sessionBinder = privilegedBinder((iSession as IInterface).asBinder())
            val session =
                newSession(
                    asInterface("android.content.pm.IPackageInstallerSession", sessionBinder)
                )
            session.use {
                file.inputStream().use { input ->
                    it.openWrite("update.apk", 0, file.length()).use { output ->
                        input.copyTo(output)
                        it.fsync(output)
                    }
                }
                it.commit(resultSender)
            }
        } catch (e: Throwable) {
            runCatching { packageInstaller.abandonSession(sessionId) }
            throw e
        }
    }

    /** `IPackageManager.getPackageInstaller()` over Shizuku's uid; returns the installer binder. */
    private fun packageInstallerService(): IBinder {
        val pmBinder = privilegedBinder(SystemServiceHelper.getSystemService("package"))
        val iPackageManager = asInterface("android.content.pm.IPackageManager", pmBinder)
        return (call(iPackageManager, "getPackageInstaller") as IInterface).asBinder()
    }

    private fun privilegedBinder(binder: IBinder): IBinder = ShizukuBinderWrapper(binder)

    /** `PackageInstaller(IPackageInstaller, installerPackageName, [attributionTag,] userId)`. */
    private fun newPackageInstaller(iInstaller: Any): PackageInstaller {
        val iface = Class.forName("android.content.pm.IPackageInstaller")
        val constructor =
            PackageInstaller::class.java.declaredConstructors.first {
                it.parameterTypes.firstOrNull() == iface
            }
        var strings = 0
        val args =
            constructor.parameterTypes.map { type ->
                when (type) {
                    iface -> iInstaller
                    String::class.java -> (if (strings++ == 0) installerName() else null)
                    Int::class.javaPrimitiveType -> Process.myUserHandle().hashCode()
                    else -> error("Unexpected PackageInstaller constructor parameter $type")
                }
            }
        constructor.isAccessible = true
        return unwrap { constructor.newInstance(*args.toTypedArray()) as PackageInstaller }
    }

    private fun newSession(iSession: Any): PackageInstaller.Session {
        val iface = Class.forName("android.content.pm.IPackageInstallerSession")
        val constructor =
            PackageInstaller.Session::class.java.getDeclaredConstructor(iface).apply {
                isAccessible = true
            }
        return unwrap { constructor.newInstance(iSession) }
    }

    /** The installer package the session is recorded under: the shell (or root) Shizuku runs as. */
    private fun installerName(): String =
        if (runCatching { Shizuku.getUid() }.getOrDefault(2000) == 0) "root"
        else "com.android.shell"

    private fun asInterface(className: String, binder: IBinder): Any {
        val stub = Class.forName("$className\$Stub")
        return unwrap { stub.getMethod("asInterface", IBinder::class.java).invoke(null, binder)!! }
    }

    private fun call(target: Any, name: String, vararg args: Any): Any {
        val method =
            target.javaClass.methods.first {
                it.name == name && it.parameterTypes.size == args.size
            }
        return unwrap { method.invoke(target, *args)!! }
    }

    private inline fun <T> unwrap(block: () -> T): T =
        try {
            block()
        } catch (e: InvocationTargetException) {
            throw e.targetException ?: e
        }
}
