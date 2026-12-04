package org.demalab.gradle.openapi

import org.eclipse.jgit.errors.MissingObjectException
import org.eclipse.jgit.lib.Repository
import org.eclipse.jgit.revwalk.RevTree
import org.eclipse.jgit.revwalk.RevWalk
import org.eclipse.jgit.storage.file.FileRepositoryBuilder
import org.eclipse.jgit.treewalk.TreeWalk
import org.eclipse.jgit.treewalk.filter.PathFilterGroup
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.UntrackedTask
import java.io.File

/**
 * +----------------------------------------------------------+
 * | Compares every contract with the git revision given as   |
 * | base and fails when its api files changed while its      |
 * | info version stayed the same, so no released client      |
 * | artifact is silently replaced.                           |
 * +----------------------------------------------------------+
 */
@UntrackedTask(because = "Reads git history, which is not a declared input")
abstract class VerifyVersionsTask : DefaultTask() {

    @get:Internal
    abstract val base: Property<String>

    @get:Internal
    abstract val root: DirectoryProperty

    @get:Internal
    abstract val directory: DirectoryProperty

    @TaskAction
    fun verify() {
        val revision = base.orNull ?: throw GradleException("Property base is not set in project $path")
        val git = FileRepositoryBuilder().findGitDir(directory.get().asFile).gitDir
            ?: throw GradleException("No git repository found above ${directory.get().asFile}")
        FileRepositoryBuilder().setGitDir(git).build().use { repository ->
            val tree = tree(repository, revision)
            val offenders = contracts(root.get().asFile).filter { unbumped(repository, tree, it) }
            if (offenders.isNotEmpty()) {
                throw GradleException("Contracts changed without an info.version bump: ${offenders.map { it.artifact }}")
            }
        }
    }

    private fun tree(repository: Repository, revision: String): RevTree {
        val id = repository.resolve(revision) ?: throw GradleException("Revision $revision is not found in ${repository.directory}")
        return try {
            RevWalk(repository).use { it.parseTree(id) }
        } catch (failure: MissingObjectException) {
            throw GradleException("Revision $revision is missing from the history of ${repository.directory}", failure)
        }
    }

    private fun unbumped(repository: Repository, tree: RevTree, contract: Contract): Boolean {
        val top = repository.workTree
        val before = snapshot(repository, tree, contract.spec.parentFile.relativeTo(top).invariantSeparatorsPath)
        val spec = contract.spec.relativeTo(top).invariantSeparatorsPath
        val old = before[spec] ?: return false
        val after = files(top, contract.spec.parentFile)
        return before != after && version(old, spec) == contract.version
    }

    private fun snapshot(repository: Repository, tree: RevTree, prefix: String): Map<String, String> =
        TreeWalk(repository).use { walk ->
            walk.addTree(tree)
            walk.isRecursive = true
            walk.filter = PathFilterGroup.createFromStrings(prefix)
            buildMap { while (walk.next()) put(walk.pathString, text(repository.open(walk.getObjectId(0)).bytes)) }
        }

    private fun files(top: File, dir: File): Map<String, String> =
        dir.walkTopDown().filter { it.isFile }.associate { it.relativeTo(top).invariantSeparatorsPath to text(it.readBytes()) }

    private fun text(bytes: ByteArray): String = bytes.toString(Charsets.UTF_8).replace("\r\n", "\n")
}
