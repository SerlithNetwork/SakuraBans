# SakuraBans web

One Nuxt 4 application that serves the landing page (`/`), the documentation (`/docs/**`), the
web editor (`/editor`, `/editor/<id>`) and the editor's backend: a short-lived store of encrypted
blobs and the live-apply WebSocket.

The contract with the plugin is [`../protocol/EDITOR_PROTOCOL.md`](../protocol/EDITOR_PROTOCOL.md).
Both sides test against [`../protocol/fixtures/`](../protocol/fixtures).

## Layout

```
app/                   pages, components (editor UI in components/editor), composables
content/docs/          the documentation (Markdown, Nuxt Content)
server/api/            the HTTP routes and the socket route
server/lib/            blob store, rate limiter, live-apply hub
server/plugins/        storage mount, purge timer, security headers
shared/protocol/       Zod schemas, sealing, format handling
shared/editor/         draft model, change sets, validation, save flow, scope resolution
shared/duration.ts     the plugin's duration grammar
shared/minimessage.ts  the MiniMessage parser used for previews
shared/discord.ts      the Discord markdown parser used for webhook previews
tests/                 Vitest: contract tests against ../protocol/fixtures and unit tests
scripts/e2e.mjs        end-to-end check of the built server
```

## Developing

You need Node 24 or newer and pnpm 12.

```bash
pnpm install
pnpm dev
```

The development server listens on `http://127.0.0.1:3000`. To use it from a test server, set
`web.url: http://127.0.0.1:3000` in the server's `config.yml`, then run `/sb reload` and
`/sb editor`.

The security headers are only sent by the built server. Test it before you deploy.

## Checking

```bash
pnpm lint
pnpm typecheck
pnpm test
pnpm build
node scripts/e2e.mjs
```

`scripts/e2e.mjs` starts the built server and checks every route, so run it after `pnpm build`.

## Running

```bash
pnpm build
node .output/server/index.mjs
```

With Docker, build from the repository root, because the image needs `protocol/`:

```bash
docker build -f web/Dockerfile -t sakurabans-web .
docker run -d -p 3000:3000 -v sakurabans-editor:/data sakurabans-web
```

Or use Compose:

```bash
docker compose -f web/docker-compose.yml up -d
```

Live apply keeps socket state in the memory of one process. Run a single process, or route all
requests of a session to the same process.

## Configuring

Server settings are environment variables. [`.env.example`](.env.example) lists them with their
defaults, and the docs page
[Hosting the editor yourself](content/docs/6.web-editor/2.self-hosting.md) describes them.

Site links are in [`app/app.config.ts`](app/app.config.ts) under `links`: `repository`,
`download`, `issues` and `community`. A link is hidden while it is empty.
