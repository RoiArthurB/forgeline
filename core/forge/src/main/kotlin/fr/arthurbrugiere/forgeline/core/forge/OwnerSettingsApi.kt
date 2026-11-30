package fr.arthurbrugiere.forgeline.core.forge

import fr.arthurbrugiere.forgeline.core.model.OrgMembers
import fr.arthurbrugiere.forgeline.core.model.Owner
import fr.arthurbrugiere.forgeline.core.model.OwnerSettings
import fr.arthurbrugiere.forgeline.core.model.OwnerSettingsChange
import fr.arthurbrugiere.forgeline.core.model.RepoDeletion
import fr.arthurbrugiere.forgeline.core.model.UserSummary

interface OwnerSettingsApi {
    val profileSupported: Boolean get() = false

    val organizationsSupported: Boolean get() = false

    suspend fun settings(token: String, owner: Owner): ForgeResult<OwnerSettings> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun change(token: String, owner: Owner, change: OwnerSettingsChange): ForgeResult<OwnerSettings> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun administers(token: String, organization: String): ForgeResult<Boolean> = ForgeResult.Success(false)

    fun blocksSupported(owner: Owner): Boolean = false

    suspend fun blocked(token: String, owner: Owner): ForgeResult<List<UserSummary>> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun setBlocked(token: String, owner: Owner, login: String, blocked: Boolean): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    fun avatarSupported(owner: Owner): Boolean = false

    fun avatarRemovable(owner: Owner): Boolean = false

    suspend fun setAvatar(token: String, owner: Owner, image: ByteArray, mimeType: String): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun removeAvatar(token: String, owner: Owner): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    val renamesOrganizations: Boolean get() = false
    val deletesOrganizations: Boolean get() = false

    suspend fun renameOrganization(token: String, organization: String, name: String): ForgeResult<String> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun deleteOrganization(token: String, organization: String): ForgeResult<RepoDeletion> = ForgeResult.Failure(ForgeError.Unsupported)

    val membersSupported: Boolean get() = false

    suspend fun members(token: String, organization: String): ForgeResult<OrgMembers> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun setRole(token: String, organization: String, member: String, role: String): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun removeMember(token: String, organization: String, member: String): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun invite(token: String, organization: String, invitee: String, role: String): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun cancelInvitation(token: String, organization: String, invitation: String): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)
}

object NoOwnerSettingsApi : OwnerSettingsApi
