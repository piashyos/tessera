package app.tessera.test.fakes

import app.tessera.data.update.AppPackageInfo
import app.tessera.domain.model.ArchiveInfo
import java.util.concurrent.CountDownLatch

class FakeAppPackageInfo(
    var installedVersion: String? = "0.17.1",
    var installedSigners: Set<String>? = setOf("own-key"),
    var archiveInfo: ArchiveInfo? = ArchiveInfo("app.tessera", setOf("own-key")),
) : AppPackageInfo {
    @Volatile
    var archiveGate: CountDownLatch? = null
    val archiveStarted = CountDownLatch(1)
    val archivePaths = mutableListOf<String>()

    override fun installedVersionName(): String? = installedVersion

    override fun installedSigners(): Set<String>? = installedSigners

    override fun archive(path: String): ArchiveInfo? {
        archivePaths += path
        archiveStarted.countDown()
        archiveGate?.await()
        return archiveInfo
    }
}
