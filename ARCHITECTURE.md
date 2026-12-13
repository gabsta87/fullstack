# Architecture

How the parts of Venus fit together. Setup and commands: [README.md](README.md); backend rules:
[serv/README.md](serv/README.md); front rules: [front/README.md](front/README.md).

## Parts

```
browser ── nginx (front container, :8888 → :8081)
             ├── /         Angular app (static files)
             ├── /api/**   → backend :8080 (REST + SSE)
             └── /media/** → public media volume (served with a sandbox CSP)
backend ── MySQL (venus-db), media volumes (public / private certification photos)
phpMyAdmin :8082 (local network only)
```

| Part | Role |
|---|---|
| `front/` | Angular + Ionic single-page app. Talks only to `/api` (JWT in the `Authorization` header) and reads `/media`. |
| nginx | Serves the app, proxies `/api` to the backend (buffering off for SSE), serves the public media read-only. Its access log keeps the path only (no query string, no referrer). |
| `serv/` | Spring Boot REST backend: accounts, profiles, gallery, phone directory, moderation, admin. Runs as an unprivileged user (`docker-entrypoint.sh`). |
| MySQL | All data; schema kept by Hibernate (`ddl-auto: update`). Table names are fixed in `TableNames`. |

## A request, end to end

1. The browser calls `/api/...`; nginx forwards it to the backend without the `/api` prefix.
2. `SecurityConfig`: the JWT is decoded and `VenusJwtAuthenticationConverter` reloads the account (unknown, banned
   or revoked token → 401). The URL rules check the role, and for `/admin/**` the admin right.
3. `CurrentUserArgumentResolver` hands the account to the controller (a `Worker`, `Client`, `Admin`... parameter).
4. The controller validates the body (`@Valid`, limits in `InputLimits`) and calls a service; the service holds the
   rules, writes through the repositories, logs admin actions in the audit log (`AdminAuditService`).
5. After the commit, `SseStreamService` pushes live events: to the account concerned (`/account/stream`) and to
   every open admin page (`/admin/stream`).
6. Errors: a service throws `ResponseStatusException` or `ApiException`; `GlobalExceptionHandler` turns anything
   else into a clean 4xx / 500 without internal detail.

Admin endpoints are grouped per dashboard tab (`AdminAccountController`, `AdminCertificationController`,
`AdminCatalogController`, `AdminModerationController`, `AdminLegalController`, `AdminTeamController`,
`AdminSupportController`), with their logic in `services/admin`.

## Media

- Uploads go through `MediaStorageService`: type detected from the content, images re-encoded (no EXIF), quotas.
- Public photos and videos: volume `media-data` (`/var/serv-media`), served by nginx under `/media`.
- Videos are re-encoded in the background by ffmpeg (`VideoProcessingService`, one at a time); raw uploads never
  reach the public folder.
- Private files (certification photos, age verification documents): volume `private-media` (`/var/serv-private`),
  never under `/media`; served to admins only, by the backend, with `no-store`.

## Phone directory

Advertisers rate the phone numbers of their clients and look a number up before meeting someone
(`services/directory/DirectoryService`, tables `directory_*`). It used to be a separate service; it is now part of
the backend (a lawyer confirmed that a number alone does not identify a person).

- Numbers are stored in E.164 form (`PhoneNumbers`, libphonenumber; any country, Swiss by default when typed
  without a prefix). They travel in request bodies, never in URLs, and are never logged (logs use entry ids).
- One rating per advertiser and number (rating again replaces it, the author can withdraw it). Positive 4-5, neutral 3,
  negative 1-2; negative ratings are shown, and counted, only from two of them, against a single false accusation.
  Reasons only on ratings of 3 or less, "other" needs a comment.
- Lookups never say who wrote a rating; admins see the number and the author's account, hide, show again or delete
  (audit log). Deleting an account keeps its ratings without an author.
- Access: an initial period from the first visit, then a few days per new rating; a waiting time between ratings
  (admin settings); 100 lookups per advertiser and day (`AbuseProtectionService`).

## Background work

No scheduled job may be added without discussion (small NAS CPU): expiries and reminders are computed when a page
asks. The existing ones are a nightly purge of expired tokens and, every 10 minutes, the eviction of the in-memory
throttling counters (`AbuseProtectionService`).
