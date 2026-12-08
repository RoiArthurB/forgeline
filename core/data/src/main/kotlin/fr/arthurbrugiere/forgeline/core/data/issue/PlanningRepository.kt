package fr.arthurbrugiere.forgeline.core.data.issue

import fr.arthurbrugiere.forgeline.core.data.account.AccountRepository
import fr.arthurbrugiere.forgeline.core.data.account.tokenOn
import fr.arthurbrugiere.forgeline.core.forge.ForgeClients
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.IssueApi
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.LabelDraft
import fr.arthurbrugiere.forgeline.core.model.MilestoneDetails
import fr.arthurbrugiere.forgeline.core.model.MilestoneDraft
import fr.arthurbrugiere.forgeline.core.model.MilestoneState
import fr.arthurbrugiere.forgeline.core.model.RepoAccess
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoLabel
import javax.inject.Inject
import javax.inject.Singleton

interface PlanningRepository {
    fun managesLabels(forge: ForgeInstance): Boolean

    fun describesLabels(forge: ForgeInstance): Boolean

    fun managesMilestones(forge: ForgeInstance): Boolean

    suspend fun mayManage(repo: RepoId): Boolean

    suspend fun labels(repo: RepoId): ForgeResult<List<RepoLabel>>

    suspend fun createLabel(repo: RepoId, draft: LabelDraft): ForgeResult<RepoLabel>

    suspend fun updateLabel(repo: RepoId, label: RepoLabel, draft: LabelDraft): ForgeResult<RepoLabel>

    suspend fun deleteLabel(repo: RepoId, label: RepoLabel): ForgeResult<Unit>

    suspend fun milestones(repo: RepoId, state: MilestoneState): ForgeResult<List<MilestoneDetails>>

    suspend fun createMilestone(repo: RepoId, draft: MilestoneDraft): ForgeResult<MilestoneDetails>

    suspend fun updateMilestone(repo: RepoId, milestone: MilestoneDetails, draft: MilestoneDraft): ForgeResult<MilestoneDetails>

    suspend fun setMilestoneState(repo: RepoId, milestone: MilestoneDetails, state: MilestoneState): ForgeResult<MilestoneDetails>

    suspend fun deleteMilestone(repo: RepoId, milestone: MilestoneDetails): ForgeResult<Unit>
}

@Singleton
class DefaultPlanningRepository @Inject constructor(
    private val clients: ForgeClients,
    private val accounts: AccountRepository,
) : PlanningRepository {
    override fun managesLabels(forge: ForgeInstance) = clients.issues(forge).managesLabels

    override fun describesLabels(forge: ForgeInstance) = clients.issues(forge).describesLabels

    override fun managesMilestones(forge: ForgeInstance) = clients.issues(forge).managesMilestones

    override suspend fun mayManage(repo: RepoId): Boolean {
        val rights = signedIn(repo.forge) { access(it, repo) } as? ForgeResult.Success ?: return false
        return rights.value.access >= RepoAccess.WRITE
    }

    private suspend fun <T> signedIn(forge: ForgeInstance, call: suspend IssueApi.(token: String) -> ForgeResult<T>): ForgeResult<T> {
        val token = accounts.tokenOn(forge) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        return clients.issues(forge).call(token)
    }

    private fun invalid(): ForgeResult.Failure = ForgeResult.Failure(ForgeError.Http(422, null))

    override suspend fun labels(repo: RepoId) = signedIn(repo.forge) { repoLabels(it, repo) }

    override suspend fun createLabel(repo: RepoId, draft: LabelDraft): ForgeResult<RepoLabel> =
        if (!draft.isValid) invalid() else signedIn(repo.forge) { createLabel(it, repo, draft) }

    override suspend fun updateLabel(repo: RepoId, label: RepoLabel, draft: LabelDraft): ForgeResult<RepoLabel> =
        if (!draft.isValid) invalid() else signedIn(repo.forge) { updateLabel(it, repo, label, draft) }

    override suspend fun deleteLabel(repo: RepoId, label: RepoLabel) = signedIn(repo.forge) { deleteLabel(it, repo, label) }

    override suspend fun milestones(repo: RepoId, state: MilestoneState) =
        clients.issues(repo.forge).milestoneDetails(accounts.tokenOn(repo.forge), repo, state)

    override suspend fun createMilestone(repo: RepoId, draft: MilestoneDraft): ForgeResult<MilestoneDetails> =
        if (!draft.isValid) invalid() else signedIn(repo.forge) { createMilestone(it, repo, draft) }

    override suspend fun updateMilestone(repo: RepoId, milestone: MilestoneDetails, draft: MilestoneDraft): ForgeResult<MilestoneDetails> =
        if (!draft.isValid) invalid() else signedIn(repo.forge) { updateMilestone(it, repo, milestone, draft) }

    override suspend fun setMilestoneState(repo: RepoId, milestone: MilestoneDetails, state: MilestoneState) =
        signedIn(repo.forge) { setMilestoneState(it, repo, milestone, state) }

    override suspend fun deleteMilestone(repo: RepoId, milestone: MilestoneDetails) = signedIn(repo.forge) { deleteMilestone(it, repo, milestone) }
}
