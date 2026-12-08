# SourceHut

[SourceHut](https://sourcehut.org) is a suite of services rather than one forge: git.sr.ht holds repositories, todo.sr.ht tickets, lists.sr.ht mailing lists (where patches are sent and reviewed, instead of pull requests), builds.sr.ht CI, and meta.sr.ht accounts. Forgeline reads git.sr.ht, todo.sr.ht, lists.sr.ht and builds.sr.ht through their GraphQL APIs (`https://git.sr.ht/query`, `https://todo.sr.ht/query`, `https://lists.sr.ht/query`, `https://builds.sr.ht/query`), with the client in `forge/sourcehut`, as `ForgeType.SOURCEHUT`. People are written as SourceHut writes them, `~name`, so a repository's address in the app is its address on the web.

## Signing in

SourceHut's API answers nothing without a token: every call is a person's, even for a public repository. So SourceHut has its own choice on the sign-in screen, which asks for a personal access token made on meta.sr.ht (OAuth → Generate new token). Read access to git.sr.ht (`PROFILE`, `REPOSITORIES` and `OBJECTS`) is enough for repositories; tickets want todo.sr.ht too, read to read them (`TRACKERS`, `TICKETS`, `EVENTS`, `SUBSCRIPTIONS`) and write to comment, open, resolve, label and assign. A token without todo.sr.ht shows no tickets. Without signing in, a SourceHut repository or link opened in the app asks to sign in.

Browser sign-in isn't offered: SourceHut's OAuth 2.0 clients are registered with a secret, which an app with no server of its own can't keep, and it has no device flow. Tokens last a year at most; when one runs out, the account asks to sign in again, as any forge's does.

## What works

- **Repositories:** description, README, files and folders, any file (from its content address beyond 128 KiB), branches and tags.
- **History:** a repository's commits from any branch or tag (`repository.log`, paged by its cursor), each opening on the files it changed, read from its unified diff (`Commit.diff`). git.sr.ht's log takes no path, so a folder or a file has no History button. `git.sr.ht/~name/repo/log[/<ref>]` and `/commit/<sha>` links open in the app.
- **Releases:** SourceHut's are its tags, as its refs page shows them: an annotated tag's message, and the files attached to it (signatures, tarballs). The source archive is git.sr.ht's `/archive/<tag>.tar.gz`.
- **People:** a profile's bio, location, website and repositories, private ones too for the token's owner.
- **One's profile:** bio, pronouns, location, website and email, changed on meta.sr.ht (`updateUser`, a third Apollo service, `src/main/meta-graphql`). It wants a token with meta.sr.ht's `PROFILE` scope written to; a new email takes effect once confirmed from the email SourceHut sends. A picture is sent as an `Upload` in a GraphQL multipart request, and taken away by clearing it.
- **Tickets:** a repository's are its owner's tracker of the same name on todo.sr.ht, SourceHut's own convention (`~sircmpwn/scdoc`'s are `todo.sr.ht/~sircmpwn/scdoc`); a repository without one has no Issues tab. A ticket reads as a conversation: its comments (their latest wording), resolving and reopening with the resolution, other statuses (Confirmed, In progress, Pending), labels, assignments and mentions from other tickets. Signed in, one comments, opens a ticket, edits its subject and text, subscribes, and as the tracker's ACL allows labels, assigns (its owner or oneself: SourceHut lists nobody else), resolves (fixed, won't fix, a duplicate, or closed) and reopens; its owner deletes. todo.sr.ht filters nothing and pages by cursor: open and resolved tickets, and words, are told apart in the app, and a ticket's events are read at once.
- **Patchsets:** a repository's Pull requests tab lists the patchsets of its owner's mailing list named `<repo>-devel`, else `<repo>-dev`, else `<repo>` (the convention, as for trackers); a repository without one has no Pull requests tab, and one with a list but no tracker shows Pull requests without Issues. A patchset reads as a pull request: its cover letter as the description, its status (proposed, needs revision, approved; applied reads as merged, rejected and superseded as closed) and version as labels, its patches as commits each opening on its diff, the files they change put together, the thread's replies as comments (patches and the cover letter left out, signatures cut), and its tools (a CI's report, such as builds.sr.ht's) as checks. Replies are emails, so the comment box says so instead; whoever lists.sr.ht lets closes a patchset (rejected) and reopens it (proposed). Applying a patchset is `git am`, outside any API. It wants a token with lists.sr.ht's `LISTS`, `EMAILS` and `PATCHES` read, and `PATCHES` written to change a status.
- **Builds:** a repository's Actions tab lists its owner's builds.sr.ht jobs whose first tag is the repository's name, as a build submitted on push is tagged (`~sircmpwn/scdoc`'s are tagged `scdoc`, its second tag naming the manifest, such as `scdoc/.build.yml`) (the owner's latest three pages of jobs, 30 runs at most). A job reads as a run with one job, its steps the setup and each task; its log is the setup's and each task's, one after the other. Signed in with builds.sr.ht's `JOBS` written to, a running job is cancelled. builds.sr.ht has no re-run (a job is resubmitted from its manifest on the website). It wants a token with builds.sr.ht's `JOBS` read access; without it the tab shows the error SourceHut answers.
- **Links:** `git.sr.ht/~name`, a repository, a file (`/tree/<ref>/item/<path>`), a tag (`/refs/<tag>`), and `todo.sr.ht/~name/tracker/12` (as the ticket of the repository named as its tracker) open in the app.

## What doesn't

| Need | Why | In Forgeline |
|---|---|---|
| Replying to or opening a patchset, applying one | Patches and replies are emails (`git send-email`), applied with `git am` | Said on the patchset; no New pull request button |
| A list not named after the repository | Lists aren't tied to repositories (many projects share `~owner/public-inbox`) | No Pull requests tab |
| A tracker not named as a repository | Trackers aren't tied to repositories; the convention is all there is to go by | Its tickets open in the browser |
| Editing a comment, milestones, types, locks | todo.sr.ht's API has none of them | Not offered |
| Pictures in tickets and comments | todo.sr.ht keeps no attachments (`SubmitCommentInput` is text only) | Not offered |
| Re-running a build, workflows to start | builds.sr.ht's API resubmits a manifest, not a job; there is no workflow file to dispatch | On the website |
| Stars, watching, forks, followers | SourceHut has none of them | Not shown (`ForgeType.isSocial`) |
| Feed, Inbox, search | No activity feed or notifications API; search covers one's own repositories only | Not offered for a SourceHut account |
| Trending | Nothing to rank by | SourceHut isn't on the Trending page |
| Languages, topics, avatars | Not in the API | Left out |

Self-hosted SourceHut instances aren't supported yet: each service has its own host, which the sign-in screen would have to ask for.

## Where it comes from

The queries were written from git.sr.ht's schema (`api/graph/schema.graphqls`) and resolvers, read from its source on 2026-11-02, todo.sr.ht's (`src/main/todo-graphql`, a second Apollo service) on 2026-11-06, and builds.sr.ht's (`src/main/builds-graphql`) and lists.sr.ht's (`src/main/lists-graphql`) on 2026-12-08, from their modules on proxy.golang.org. The nightly check also reads `~sircmpwn/hare`'s patchsets and `~sircmpwn/scdoc`'s builds, skipped when the token lacks those services. `SourceHutLiveTest` checks them nightly against `~sircmpwn/scdoc` and its tracker when the `SOURCEHUT_LIVE_TOKEN` secret is set (a read-only personal access token, with todo.sr.ht's read access for the tickets), and is skipped without it.
