# Third-party notices

The 0.9.0 Alpha distribution includes only the ESP32 registration signer. The browser wallet extension is archived separately. Its notices below are retained for historical reference.

This file lists third-party components and assets used by SHiNE. It is a practical attribution file for repository publication; individual dependency artifacts may include additional license text in their own packages.

## Twemoji

SHiNE UI uses Twemoji graphics for emoji rendering in the chat emoji picker and emoji-only messages.

- Source: https://github.com/twitter/twemoji
- Graphics license: Creative Commons Attribution 4.0 International (CC BY 4.0)
- Code license: MIT
- License text: https://creativecommons.org/licenses/by/4.0/

Attribution:

Emoji graphics by Twemoji, licensed under CC BY 4.0.

Changes in SHiNE:

- Emoji are stored and sent as normal Unicode text.
- Twemoji SVG graphics are used only as a visual rendering layer in the web UI.
- The UI loads Twemoji SVG assets from the pinned `twitter/twemoji@14.0.2` package via jsDelivr.

## Source Serif 4

SHiNE UI uses the Source Serif 4 typeface for the end-to-end encryption notice in direct messages (`shine-UI/assets/fonts/source-serif-4-*.woff2`).

- Copyright: © 2014 - 2021 Adobe Systems Incorporated, with Reserved Font Name 'Source'
- License: SIL Open Font License 1.1, https://openfontlicense.org
- Source: https://github.com/adobe-fonts/source-serif, unmodified Cyrillic and Latin files as distributed by Google Fonts

## QR Code Generator

SHiNE UI includes `shine-UI/js/vendor-qrcode-generator.js`.

- Project: QR Code Generator for JavaScript
- Copyright: Kazuhiko Arase
- License: MIT
- Source: http://www.d-project.com/

## SHiNE project-owned visual assets

SHiNE logos, icons and generated visual assets in `shine-UI/assets/` and `shine-UI/img/` are project-owned assets, unless a specific file says otherwise.

## Solana JavaScript libraries

SHiNE UI and Solana tooling use Solana JavaScript libraries, including `@solana/web3.js`.

- Package: `@solana/web3.js`
- License: MIT
- Source: https://github.com/solana-foundation/solana-web3.js

Some Solana JavaScript dependency trees include additional packages under permissive licenses such as MIT, Apache-2.0, BSD, ISC, 0BSD and CC0-1.0.

Known stricter dependency:

- Package: `rpc-websockets`
- License: LGPL-3.0-only
- Used transitively through Solana JavaScript dependencies in `shine-solana/shine` and `SHiNE-browser-plugin-wallet`.

## Noble cryptography libraries

SHiNE browser wallet/vendor bundles include Noble cryptography code.

- Packages: `@noble/curves`, `@noble/hashes`
- License: MIT
- Source: https://github.com/paulmillr/noble-curves and https://github.com/paulmillr/noble-hashes

## Java server dependencies

The SHiNE Java server uses third-party dependencies from Maven Central, including:

- Eclipse Jetty (`org.eclipse.jetty:*`) - EPL-2.0 / Apache-2.0 family licensing
- Bouncy Castle (`org.bouncycastle:bcprov-jdk18on`) - Bouncy Castle permissive license
- Jackson (`com.fasterxml.jackson.core:jackson-databind`) - Apache-2.0
- Logback (`ch.qos.logback:logback-classic`) - EPL-1.0 / LGPL-2.1
- SLF4J (`org.slf4j:slf4j-api`) - MIT
- PostgreSQL JDBC (`org.postgresql:postgresql`) - BSD-2-Clause
- Web Push Java library (`nl.martijndwars:web-push`) - Apache-2.0
- JUnit (`org.junit:*`) - EPL-2.0

## Gradle Wrapper

The repository includes Gradle wrapper scripts.

- License: Apache License 2.0
- Source: https://gradle.org/

## Expanded inventory and verification notes (2026-11-05)

This section extends, rather than replaces, the original notices above. It is based on the source snapshot `SHiNE-bundle-2026.11.05-18.57.44.zip` and the dependency declarations and lockfiles inside it. External upstream license information was consulted for selected libraries; where exact release-level licensing was not available, the entry explicitly says so.

**Scope and limitations.** This is an attribution and license *inventory*, not a legal opinion or a certification of complete license compliance. Package-lock license fields are recorded metadata and are not a substitute for reviewing each installed package’s LICENSE/NOTICE files. Cargo.lock contains no license metadata. Java transitive dependencies, build tools, upstream bundled-code composition, and individual image provenance are not exhaustively resolved in the provided snapshot.

**Project licensing is separate.** SHiNE-owned source code is licensed under GNU AGPL version 3 or (at the recipient’s option) any later version (`AGPL-3.0-or-later`); see `COPYRIGHT` and `LICENSE`. The `"license": "AGPL-3.0-or-later"` fields in SHiNE-owned npm manifests identify the project license, while `"private": true` prevents accidental npm publication. These settings do not revoke, replace, or override any third-party license. All applicable upstream third-party notices and license obligations must be preserved and complied with.

**Definitions:** "direct" = explicitly declared in a project manifest; "transitive" = installed as a dependency of another package; "vendored" = third-party library code stored as a file in the repository; "CDN" = loaded at runtime from an external network URL. *Source availability and redistribution requirements may differ for each.*

### Browser UI: bundled and remotely loaded libraries

| Component / files | Verified or reported license | Evidence and important notes |
| --- | --- | --- |
| Twemoji graphics, `twitter/twemoji@14.0.2` | CC BY 4.0 (graphics); MIT (code) | Runtime images loaded from jsDelivr. Keep prominent attribution to Twemoji; emoji content remains Unicode text. https://github.com/twitter/twemoji |
| QR Code Generator, `shine-UI/js/vendor-qrcode-generator.js` | MIT | Source copyright / MIT header identifies Kazuhiko Arase. http://www.d-project.com/ |
| Solana Web3, `shine-UI/js/vendor/solana-web3.iife.min.js` | MIT (top-level package) | Prebuilt third-party JavaScript with nested dependencies and embedded license material. Exact file version should be matched to its original build when re-vendoring. https://github.com/solana-foundation/solana-web3.js |
| Solana Web3 loader, `shine-UI/js/vendor/solana-web3-loader.js` | SHiNE integration / verify origin | Local loader for the third-party bundle; not itself a distinct upstream npm package in the snapshot. |
| Noble curves, `shine-UI/js/vendor/noble/curves-ed25519-1.5.0.bundle.mjs` | MIT | File header identifies `@noble/curves@1.5.0` via esm.sh. https://github.com/paulmillr/noble-curves |
| Noble curves, `shine-UI/js/vendor/noble/curves-ed25519-1.8.1.bundle.mjs` | MIT | File header identifies a different `@noble/curves` version (1.8.1). Verify bundle and subdependency notices as retained. |
| Noble hashes, `shine-UI/js/vendor/noble/hashes-argon2-1.8.0.bundle.mjs` | MIT | File header identifies `@noble/hashes@1.8.0`; preserves upstream acknowledgment obligation. https://github.com/paulmillr/noble-hashes |
| Turbo SDK, `shine-UI/js/vendor/turbo-sdk.web.bundle.js` | Apache-2.0 (Turbo SDK upstream) | Vendored browser bundle (~6.27 MB). Its exact Turbo SDK version is **not proven** by the archived filename; it embeds third-party code and some license banners. https://github.com/ardriveapp/turbo-sdk |
| Arweave JS, dynamically imported `arweave@1.15.7` via esm.sh | MIT | `shine-UI/js/services/arweave-file-service.js` and `arweave-wallet-service.js`; package metadata for this pinned release lists MIT. https://github.com/ArweaveTeam/arweave-js |
| Noble / Solana in wallet extension, `SHiNE-browser-plugin-wallet/js/lib/vendor/*.js` | MIT for the identified Noble and Solana packages | Generated vendor bundles include embedded code; audit the generation toolchain and preserve license notices on regeneration. |

#### Notable components inside the vendored Turbo bundle

The following names/license notices were found in the bundle’s **embedded license-information block** or recognizable upstream file comments. They are not presented as a complete software bill of materials for the minified bundle:

| Component visible in bundle | License or attribution visible in bundle |
| --- | --- |
| `js-sha3` (header names 0.8.0) | MIT; Chen, Yi-Cyuan |
| `@noble/hashes`, `@noble/curves`, `@noble/ed25519` | MIT; Paul Miller |
| `@scure/base` | MIT; Paul Miller |
| `aes-js` | MIT; Richard Moore |
| `safe-buffer` | MIT; Feross Aboukhadijeh |
| `ieee754` | BSD-3-Clause; Feross Aboukhadijeh |
| `@solana/buffer-layout` | MIT; Peter A. Bigot |
| `axios` (banner names v1.15.2) | Copyright notice for Matt Zabriskie and contributors; verify full license notice in the corresponding upstream package |

**Distribution check:** the Turbo bundle is a separately redistributed binary-like artifact (minified JavaScript). In addition to this summary, preserve every required copyright notice, NOTICE and applicable license text from the SDK release and its bundled dependencies. Merely listing "Apache-2.0" here is not necessarily sufficient.

### Solana and Metaplex JavaScript SDKs

The manifest `shine-solana/shine/package.json` directly declares the following third-party packages. Licenses and exact installed versions in this table are drawn **from that project’s `package-lock.json`**, except where explicitly annotated.

| Direct dependency | Locked version | License metadata |
| --- | --- | --- |
| `@coral-xyz/anchor` | `0.31.1` | `(MIT OR Apache-2.0)` |
| `@metaplex-foundation/mpl-token-metadata` | `3.4.0` | `Apache-2.0` |
| `@metaplex-foundation/mpl-toolbox` | `0.10.0` | `Apache-2.0` |
| `@metaplex-foundation/umi` | `1.5.1` | `MIT` |
| `@metaplex-foundation/umi-bundle-defaults` | `1.5.1` | `MIT` |
| `@metaplex-foundation/umi-web3js-adapters` | `1.5.1` | `MIT` |
| `@solana/spl-governance` | `0.3.28` | `MIT` |
| `@solana/spl-token` | `0.4.14` | `Apache-2.0` |

The extension project (`SHiNE-browser-plugin-wallet/package.json`) directly declares:

| Direct dependency | Locked version | License metadata |
| --- | --- | --- |
| `@noble/curves` | `1.5.0` | `MIT` |
| `@solana/web3.js` | `1.98.4` | `MIT` |

**Metaplex distinction:** the JavaScript/TypeScript client packages referenced here are not the same artifact as Metaplex’s on-chain Rust programs. For instance, the pinned `@metaplex-foundation/mpl-token-metadata@3.4.0` npm package records `Apache-2.0`; `@metaplex-foundation/umi@1.5.1` records MIT. Upstream Metaplex documentation distinguishes JS clients from programs with a separate Metaplex NFT license. Do not infer that SHiNE has incorporated the Rust Metaplex program simply because its JS client is a dependency. Source: https://github.com/metaplex-foundation/mpl-token-metadata .

**Anchor distinction:** `@coral-xyz/anchor@0.31.1` JavaScript package reports `(MIT OR Apache-2.0)` in the npm lock, while Rust `anchor-lang@0.31.1` has `Apache-2.0` in its published Cargo manifest. The two artifacts must not be assigned a single blanket license. Sources: https://app.unpkg.com/%40coral-xyz/anchor%400.31.1/files/package.json and https://docs.rs/crate/anchor-lang/0.31.1/source/Cargo.toml.orig .

**Transitive npm caveats:** the two lockfiles include `rpc-websockets` under `LGPL-3.0-only`, `pako@2.1.0` under `(MIT AND Zlib)`, `argparse@2.0.1` under `Python-2.0`, and `fastestsmallesttextencoderdecoder` under `CC0-1.0`. `AND` and `OR` in license expressions have distinct meanings and should be preserved exactly as shown. `rpc-websockets` appears in the wallet lock as v9.3.9 and in the Solana lock as v9.1.1.

**Missing npm metadata:** `eyes@0.1.8` and `text-encoding-utf-8@1.0.2` do not provide license values in either archived lockfile. The `text-encoding-utf-8` upstream repository includes a public-domain / Unlicense-style notice at https://github.com/arv/text-encoding-utf-8/blob/master/LICENSE.md ; however, verify that it applies to the exact npm tarball version before substituting a license expression into machine-generated inventory. The `eyes` license remains unresolved in this audit.

### Java server: explicitly declared dependencies

Gradle manifests directly declare these external Java dependencies. Versions differ between server modules; the strings below preserve the versions observed across the snapshot. The list does not include *all transitive* artifacts, or internal `project(...)` modules.

| Artifact | Declared versions | Known / reported license | Source |
| --- | --- | --- | --- |
| `org.eclipse.jetty:jetty-server` | 11.0.20 | EPL-2.0 OR Apache-2.0 (verify exact artifact metadata) | https://www.eclipse.org/jetty/ |
| `org.eclipse.jetty:jetty-servlet` | 11.0.20 | EPL-2.0 OR Apache-2.0 (verify exact artifact metadata) | https://www.eclipse.org/jetty/ |
| `org.eclipse.jetty.websocket:websocket-jetty-server` | 11.0.20 | EPL-2.0 OR Apache-2.0 (verify exact artifact metadata) | https://www.eclipse.org/jetty/ |
| `org.bouncycastle:bcprov-jdk18on` | 1.78.1 | Bouncy Castle license (MIT-style; retain upstream text) | https://www.bouncycastle.org/about/license/ |
| `com.fasterxml.jackson.core:jackson-databind` | 2.17.0, 2.17.1, 2.17.2, 2.18.1 | Apache-2.0 | https://github.com/FasterXML/jackson-databind |
| `ch.qos.logback:logback-classic` | 1.5.6 | EPL-1.0 OR LGPL-2.1 (check distribution notices) | https://logback.qos.ch/license.html |
| `org.slf4j:slf4j-api` | 2.0.13, 2.0.16 | MIT | https://www.slf4j.org/license.html |
| `org.postgresql:postgresql` | 42.7.7 | BSD-2-Clause | https://jdbc.postgresql.org/ |
| `nl.martijndwars:web-push` | 5.1.1 | Apache-2.0 (upstream project, verify packaged artifact) | https://github.com/web-push-libs/webpush-java |
| `com.squareup.okhttp3:okhttp` | 4.12.0 | Apache-2.0 (verified POM) | https://central.sonatype.com/artifact/com.squareup.okhttp3/okhttp/4.12.0 |
| `org.junit.jupiter:junit-jupiter` | 5.11.0 + BOM-managed version | EPL-2.0 (test tooling; verify components) | https://junit.org/junit5/ |
| `org.junit:junit-bom` | 5.10.0, 5.10.2, 6.0.0 | EPL-2.0 (BOM; exact version depends on project) | https://junit.org/junit5/ |
| `org.junit.platform:junit-platform-suite-api` | BOM-managed | EPL-2.0 | https://junit.org/junit5/ |
| `org.junit.platform:junit-platform-suite-engine` | BOM-managed | EPL-2.0 | https://junit.org/junit5/ |
| `org.junit.platform:junit-platform-launcher` | BOM-managed | EPL-2.0 | https://junit.org/junit5/ |

Build system components in this source snapshot: Gradle 8.14 (main server wrapper), Gradle 9.3.0 (wallet wrapper configuration), and the `com.github.johnrengelman.shadow` Gradle plugin v8.1.1. Build tooling licenses and the licenses of transitive Gradle/Maven artifacts should be checked independently when distributing executable bundles or a prepackaged developer toolchain. Official Gradle license: Apache-2.0, https://github.com/gradle/gradle/blob/master/LICENSE .

### Rust smart-contract workspace

Workspace: `shine-solana/shine/Cargo.toml`; member programs: `shine_users`, `shine_payments`, `shine_login_guard`. Member programs are SHiNE-owned code; the dependencies below are third-party code.

| Explicit Rust dependency | Declared requirement | Where | License evidence |
| --- | --- | --- | --- |
| `solana-program` | `2.1.21` in the program manifests; *resolved* `2.3.0` in Cargo.lock | All 3 programs | Apache-2.0 in upstream published `solana-program@2.3.0` Cargo.toml: https://docs.rs/crate/solana-program/2.3.0/source/Cargo.toml |
| `anchor-lang` | `=0.31.1` | `shine_payments` | Apache-2.0 for `anchor-lang@0.31.1` upstream manifest: https://docs.rs/crate/anchor-lang/0.31.1/source/Cargo.toml.orig |
| `anchor-lang` | `0.31.1`, optional | `shine_login_guard` | Same Apache-2.0 evidence; may be disabled by default, but present in lockfile |
| `pyth-solana-receiver-sdk` | `=0.6.0` | `shine_payments` | Pyth upstream repository and newer SDK versions report Apache-2.0. **Exact 0.6.0 package license not independently confirmed in this audit**: https://github.com/pyth-network/pyth-crosschain |

Cargo.lock contains **224 package entries**, including **221 registry-sourced entries** and **3 local workspace entries**. This is the locked dependency *inventory*, not an independently validated license inventory. Cargo.lock has no `license` field. For release-complete notices, collect and verify license metadata and copyright/NOTICE files of all crates from the exact locked versions (for example with `cargo metadata --locked`, `cargo license`/`cargo-about`, and the downloaded crates).

### ESP32 registration signer

The [registration signer build instructions](ESP32/esp32/ESP32-S3-Touch-AMOLED-2.16/main-device/shine_registration_signer/README.md) list the Arduino ESP32 board package and libraries used by the firmware. Review the licenses of installed dependencies before redistributing firmware binaries.

### Project-owned assets and unverified provenance

The original "SHiNE project-owned visual assets" paragraph is a statement about project intent, not proof of chain of title for every asset. Paths `shine-UI/assets/` and `shine-UI/img/` contain logos, registration imagery, UI icons, and generated artwork. No external origin can be inferred reliably from filenames alone. Before external redistribution of any reused logo, stock image, icon pack, third-party font or AI-generated asset with restricted training/service terms, confirm the creator/source and rights separately. Ordinary original SHiNE-designed images need not be listed as third-party content.

### License-family summary observed in the npm lockfiles

**`SHiNE-browser-plugin-wallet/package-lock.json`** — 84 node_modules entries:

| Lockfile license metadata | Entries |
| --- | ---: |
| `MIT` | 72 |
| `Apache-2.0` | 3 |
| `BSD-3-Clause` | 3 |
| `NOT SPECIFIED IN LOCK` | 2 |
| `0BSD` | 1 |
| `BSD-2-Clause` | 1 |
| `ISC` | 1 |
| `LGPL-3.0-only` | 1 |

**`shine-solana/shine/package-lock.json`** — 250 node_modules entries:

| Lockfile license metadata | Entries |
| --- | ---: |
| `MIT` | 197 |
| `ISC` | 22 |
| `Apache-2.0` | 14 |
| `BSD-3-Clause` | 8 |
| `NOT SPECIFIED IN LOCK` | 2 |
| `(MIT AND Zlib)` | 1 |
| `(MIT OR Apache-2.0)` | 1 |
| `0BSD` | 1 |
| `BSD-2-Clause` | 1 |
| `CC0-1.0` | 1 |
| `LGPL-3.0-only` | 1 |
| `Python-2.0` | 1 |

### Publication / redistribution checklist

1. Keep this file alongside the project, but do not treat it as an unconditional grant of a license for SHiNE itself.
2. For source redistribution, retain copyright and LICENSE/NOTICE files shipped with third-party code; avoid stripping headers from vendored sources.
3. When distributing generated JARs, browser bundles, Solana binaries or firmware, inspect the **actual shipped artifact** and compile exact third-party licenses/NOTICE text for its contents. The source dependency list alone may be broader or narrower than the distributed product.
4. Before shipping the vendored Turbo bundle, identify its exact SDK version/build recipe and collect all embedded dependency notices, including from components not listed in the original project npm lockfiles.
5. Before a licensing-completeness claim, resolve `eyes@0.1.8`, verify the exact npm tarball notice for `text-encoding-utf-8@1.0.2`, check the `pyth-solana-receiver-sdk@0.6.0` crate manifest and validate all locked Rust crates.
6. Audit transitive Maven/Gradle components from a resolved dependency report (`./gradlew dependencies`) and preserve their license data and any NOTICE requirements.
7. Review licenses for the board package and libraries used by the registration signer.
8. Re-run inventories after changes to `package-lock.json`, `Cargo.lock`, build.gradle, vendored JS, external CDN dependencies or imported assets; timestamps and locks here refer only to the 2026-11-05 snapshot.

## Appendix A — npm lockfile inventory (exact snapshot)

Each table below preserves the installed **package path** and exact version from the relevant `package-lock.json`. Nested `node_modules/...` paths can represent separate installed versions of the same package; these are not duplicate mistakes. A blank license in the source lockfile is shown as `NOT SPECIFIED` rather than guessed. This appendix is a snapshot of *all lockfile entries*, including devDependencies and optional dependencies, not evidence that every package is bundled into runtime code.

<details>
<summary><strong>SHiNE-browser-plugin-wallet/package-lock.json</strong> — 84 packages (click to expand)</summary>
| Installed package path | Version | License recorded in lockfile |
| --- | --- | --- |
| `@babel/runtime` | `7.29.7` | `MIT` |
| `@esbuild/aix-ppc64` | `0.28.1` | `MIT` |
| `@esbuild/android-arm` | `0.28.1` | `MIT` |
| `@esbuild/android-arm64` | `0.28.1` | `MIT` |
| `@esbuild/android-x64` | `0.28.1` | `MIT` |
| `@esbuild/darwin-arm64` | `0.28.1` | `MIT` |
| `@esbuild/darwin-x64` | `0.28.1` | `MIT` |
| `@esbuild/freebsd-arm64` | `0.28.1` | `MIT` |
| `@esbuild/freebsd-x64` | `0.28.1` | `MIT` |
| `@esbuild/linux-arm` | `0.28.1` | `MIT` |
| `@esbuild/linux-arm64` | `0.28.1` | `MIT` |
| `@esbuild/linux-ia32` | `0.28.1` | `MIT` |
| `@esbuild/linux-loong64` | `0.28.1` | `MIT` |
| `@esbuild/linux-mips64el` | `0.28.1` | `MIT` |
| `@esbuild/linux-ppc64` | `0.28.1` | `MIT` |
| `@esbuild/linux-riscv64` | `0.28.1` | `MIT` |
| `@esbuild/linux-s390x` | `0.28.1` | `MIT` |
| `@esbuild/linux-x64` | `0.28.1` | `MIT` |
| `@esbuild/netbsd-arm64` | `0.28.1` | `MIT` |
| `@esbuild/netbsd-x64` | `0.28.1` | `MIT` |
| `@esbuild/openbsd-arm64` | `0.28.1` | `MIT` |
| `@esbuild/openbsd-x64` | `0.28.1` | `MIT` |
| `@esbuild/openharmony-arm64` | `0.28.1` | `MIT` |
| `@esbuild/sunos-x64` | `0.28.1` | `MIT` |
| `@esbuild/win32-arm64` | `0.28.1` | `MIT` |
| `@esbuild/win32-ia32` | `0.28.1` | `MIT` |
| `@esbuild/win32-x64` | `0.28.1` | `MIT` |
| `@noble/curves` | `1.5.0` | `MIT` |
| `@noble/curves/node_modules/@noble/hashes` | `1.4.0` | `MIT` |
| `@noble/hashes` | `1.8.0` | `MIT` |
| `@solana/buffer-layout` | `4.0.1` | `MIT` |
| `@solana/codecs-core` | `2.3.0` | `MIT` |
| `@solana/codecs-numbers` | `2.3.0` | `MIT` |
| `@solana/errors` | `2.3.0` | `MIT` |
| `@solana/web3.js` | `1.98.4` | `MIT` |
| `@swc/helpers` | `0.5.23` | `Apache-2.0` |
| `@types/connect` | `3.4.38` | `MIT` |
| `@types/node` | `12.20.55` | `MIT` |
| `@types/uuid` | `10.0.0` | `MIT` |
| `@types/ws` | `7.4.7` | `MIT` |
| `agentkeepalive` | `4.6.0` | `MIT` |
| `base-x` | `3.0.11` | `MIT` |
| `base64-js` | `1.5.1` | `MIT` |
| `bn.js` | `5.2.3` | `MIT` |
| `borsh` | `0.7.0` | `Apache-2.0` |
| `bs58` | `4.0.1` | `MIT` |
| `buffer` | `6.0.3` | `MIT` |
| `bufferutil` | `4.1.0` | `MIT` |
| `chalk` | `5.6.2` | `MIT` |
| `commander` | `14.0.3` | `MIT` |
| `delay` | `5.0.0` | `MIT` |
| `es6-promise` | `4.2.8` | `MIT` |
| `es6-promisify` | `5.0.0` | `MIT` |
| `esbuild` | `0.28.1` | `MIT` |
| `eventemitter3` | `5.0.4` | `MIT` |
| `eyes` | `0.1.8` | `NOT SPECIFIED` |
| `fast-stable-stringify` | `1.0.0` | `MIT` |
| `humanize-ms` | `1.2.1` | `MIT` |
| `ieee754` | `1.2.1` | `BSD-3-Clause` |
| `isomorphic-ws` | `4.0.1` | `MIT` |
| `jayson` | `4.3.0` | `MIT` |
| `jayson/node_modules/commander` | `2.20.3` | `MIT` |
| `json-stringify-safe` | `5.0.1` | `ISC` |
| `ms` | `2.1.3` | `MIT` |
| `node-fetch` | `2.7.0` | `MIT` |
| `node-gyp-build` | `4.8.4` | `MIT` |
| `rpc-websockets` | `9.3.9` | `LGPL-3.0-only` |
| `rpc-websockets/node_modules/@types/ws` | `8.18.1` | `MIT` |
| `rpc-websockets/node_modules/utf-8-validate` | `6.0.6` | `MIT` |
| `rpc-websockets/node_modules/uuid` | `14.0.0` | `MIT` |
| `rpc-websockets/node_modules/ws` | `8.21.0` | `MIT` |
| `safe-buffer` | `5.2.1` | `MIT` |
| `stream-chain` | `2.2.5` | `BSD-3-Clause` |
| `stream-json` | `1.9.1` | `BSD-3-Clause` |
| `superstruct` | `2.0.2` | `MIT` |
| `text-encoding-utf-8` | `1.0.2` | `NOT SPECIFIED` |
| `tr46` | `0.0.3` | `MIT` |
| `tslib` | `2.8.1` | `0BSD` |
| `typescript` | `6.0.3` | `Apache-2.0` |
| `utf-8-validate` | `5.0.10` | `MIT` |
| `uuid` | `8.3.2` | `MIT` |
| `webidl-conversions` | `3.0.1` | `BSD-2-Clause` |
| `whatwg-url` | `5.0.0` | `MIT` |
| `ws` | `7.5.11` | `MIT` |

</details>
<details>
<summary><strong>shine-solana/shine/package-lock.json</strong> — 250 packages (click to expand)</summary>
| Installed package path | Version | License recorded in lockfile |
| --- | --- | --- |
| `@babel/runtime` | `7.27.1` | `MIT` |
| `@coral-xyz/anchor` | `0.31.1` | `(MIT OR Apache-2.0)` |
| `@coral-xyz/anchor-errors` | `0.31.1` | `Apache-2.0` |
| `@coral-xyz/borsh` | `0.31.1` | `Apache-2.0` |
| `@metaplex-foundation/mpl-token-metadata` | `3.4.0` | `Apache-2.0` |
| `@metaplex-foundation/mpl-toolbox` | `0.10.0` | `Apache-2.0` |
| `@metaplex-foundation/umi` | `1.5.1` | `MIT` |
| `@metaplex-foundation/umi-bundle-defaults` | `1.5.1` | `MIT` |
| `@metaplex-foundation/umi-downloader-http` | `1.5.1` | `MIT` |
| `@metaplex-foundation/umi-eddsa-web3js` | `1.5.1` | `MIT` |
| `@metaplex-foundation/umi-http-fetch` | `1.5.1` | `MIT` |
| `@metaplex-foundation/umi-options` | `1.5.1` | `MIT` |
| `@metaplex-foundation/umi-program-repository` | `1.5.1` | `MIT` |
| `@metaplex-foundation/umi-public-keys` | `1.5.1` | `MIT` |
| `@metaplex-foundation/umi-rpc-chunk-get-accounts` | `1.5.1` | `MIT` |
| `@metaplex-foundation/umi-rpc-web3js` | `1.5.1` | `MIT` |
| `@metaplex-foundation/umi-serializer-data-view` | `1.5.1` | `MIT` |
| `@metaplex-foundation/umi-serializers` | `1.5.1` | `MIT` |
| `@metaplex-foundation/umi-serializers-core` | `1.5.1` | `MIT` |
| `@metaplex-foundation/umi-serializers-encodings` | `1.5.1` | `MIT` |
| `@metaplex-foundation/umi-serializers-numbers` | `1.5.1` | `MIT` |
| `@metaplex-foundation/umi-transaction-factory-web3js` | `1.5.1` | `MIT` |
| `@metaplex-foundation/umi-web3js-adapters` | `1.5.1` | `MIT` |
| `@noble/curves` | `1.9.1` | `MIT` |
| `@noble/hashes` | `1.8.0` | `MIT` |
| `@solana/buffer-layout` | `4.0.1` | `MIT` |
| `@solana/buffer-layout-utils` | `0.2.0` | `Apache-2.0` |
| `@solana/codecs` | `2.0.0-rc.1` | `MIT` |
| `@solana/codecs-core` | `2.1.1` | `MIT` |
| `@solana/codecs-data-structures` | `2.0.0-rc.1` | `MIT` |
| `@solana/codecs-data-structures/node_modules/@solana/codecs-core` | `2.0.0-rc.1` | `MIT` |
| `@solana/codecs-data-structures/node_modules/@solana/codecs-numbers` | `2.0.0-rc.1` | `MIT` |
| `@solana/codecs-data-structures/node_modules/@solana/errors` | `2.0.0-rc.1` | `MIT` |
| `@solana/codecs-data-structures/node_modules/chalk` | `5.6.2` | `MIT` |
| `@solana/codecs-data-structures/node_modules/commander` | `12.1.0` | `MIT` |
| `@solana/codecs-numbers` | `2.1.1` | `MIT` |
| `@solana/codecs-strings` | `2.0.0-rc.1` | `MIT` |
| `@solana/codecs-strings/node_modules/@solana/codecs-core` | `2.0.0-rc.1` | `MIT` |
| `@solana/codecs-strings/node_modules/@solana/codecs-numbers` | `2.0.0-rc.1` | `MIT` |
| `@solana/codecs-strings/node_modules/@solana/errors` | `2.0.0-rc.1` | `MIT` |
| `@solana/codecs-strings/node_modules/chalk` | `5.6.2` | `MIT` |
| `@solana/codecs-strings/node_modules/commander` | `12.1.0` | `MIT` |
| `@solana/codecs/node_modules/@solana/codecs-core` | `2.0.0-rc.1` | `MIT` |
| `@solana/codecs/node_modules/@solana/codecs-numbers` | `2.0.0-rc.1` | `MIT` |
| `@solana/codecs/node_modules/@solana/errors` | `2.0.0-rc.1` | `MIT` |
| `@solana/codecs/node_modules/chalk` | `5.6.2` | `MIT` |
| `@solana/codecs/node_modules/commander` | `12.1.0` | `MIT` |
| `@solana/errors` | `2.1.1` | `MIT` |
| `@solana/errors/node_modules/chalk` | `5.4.1` | `MIT` |
| `@solana/errors/node_modules/commander` | `13.1.0` | `MIT` |
| `@solana/options` | `2.0.0-rc.1` | `MIT` |
| `@solana/options/node_modules/@solana/codecs-core` | `2.0.0-rc.1` | `MIT` |
| `@solana/options/node_modules/@solana/codecs-numbers` | `2.0.0-rc.1` | `MIT` |
| `@solana/options/node_modules/@solana/errors` | `2.0.0-rc.1` | `MIT` |
| `@solana/options/node_modules/chalk` | `5.6.2` | `MIT` |
| `@solana/options/node_modules/commander` | `12.1.0` | `MIT` |
| `@solana/spl-governance` | `0.3.28` | `MIT` |
| `@solana/spl-governance/node_modules/@types/bn.js` | `4.11.6` | `MIT` |
| `@solana/spl-governance/node_modules/borsh` | `0.3.1` | `Apache-2.0` |
| `@solana/spl-token` | `0.4.14` | `Apache-2.0` |
| `@solana/spl-token-group` | `0.0.7` | `Apache-2.0` |
| `@solana/spl-token-metadata` | `0.1.6` | `Apache-2.0` |
| `@solana/web3.js` | `1.98.2` | `MIT` |
| `@solana/web3.js/node_modules/superstruct` | `2.0.2` | `MIT` |
| `@swc/helpers` | `0.5.17` | `Apache-2.0` |
| `@types/bn.js` | `5.1.6` | `MIT` |
| `@types/chai` | `4.3.20` | `MIT` |
| `@types/connect` | `3.4.38` | `MIT` |
| `@types/json5` | `0.0.29` | `MIT` |
| `@types/mocha` | `9.1.1` | `MIT` |
| `@types/node` | `22.15.19` | `MIT` |
| `@types/uuid` | `8.3.4` | `MIT` |
| `@types/ws` | `7.4.7` | `MIT` |
| `@ungap/promise-all-settled` | `1.1.2` | `ISC` |
| `agentkeepalive` | `4.6.0` | `MIT` |
| `ansi-colors` | `4.1.1` | `MIT` |
| `ansi-regex` | `5.0.1` | `MIT` |
| `ansi-styles` | `4.3.0` | `MIT` |
| `anymatch` | `3.1.3` | `ISC` |
| `argparse` | `2.0.1` | `Python-2.0` |
| `arrify` | `1.0.1` | `MIT` |
| `assertion-error` | `1.1.0` | `MIT` |
| `asynckit` | `0.4.0` | `MIT` |
| `axios` | `1.16.0` | `MIT` |
| `balanced-match` | `1.0.2` | `MIT` |
| `base-x` | `3.0.11` | `MIT` |
| `base64-js` | `1.5.1` | `MIT` |
| `bigint-buffer` | `1.1.5` | `Apache-2.0` |
| `bignumber.js` | `9.3.1` | `MIT` |
| `binary-extensions` | `2.3.0` | `MIT` |
| `bindings` | `1.5.0` | `MIT` |
| `bn.js` | `5.2.2` | `MIT` |
| `borsh` | `0.7.0` | `Apache-2.0` |
| `brace-expansion` | `1.1.11` | `MIT` |
| `braces` | `3.0.3` | `MIT` |
| `browser-stdout` | `1.3.1` | `ISC` |
| `bs58` | `4.0.1` | `MIT` |
| `buffer` | `6.0.3` | `MIT` |
| `buffer-from` | `1.1.2` | `MIT` |
| `buffer-layout` | `1.2.2` | `MIT` |
| `bufferutil` | `4.0.9` | `MIT` |
| `call-bind-apply-helpers` | `1.0.2` | `MIT` |
| `camelcase` | `6.3.0` | `MIT` |
| `chai` | `4.5.0` | `MIT` |
| `chalk` | `4.1.2` | `MIT` |
| `chalk/node_modules/supports-color` | `7.2.0` | `MIT` |
| `check-error` | `1.0.3` | `MIT` |
| `chokidar` | `3.5.3` | `MIT` |
| `cliui` | `7.0.4` | `ISC` |
| `color-convert` | `2.0.1` | `MIT` |
| `color-name` | `1.1.4` | `MIT` |
| `combined-stream` | `1.0.8` | `MIT` |
| `commander` | `2.20.3` | `MIT` |
| `concat-map` | `0.0.1` | `MIT` |
| `cross-fetch` | `3.2.0` | `MIT` |
| `debug` | `4.3.3` | `MIT` |
| `debug/node_modules/ms` | `2.1.2` | `MIT` |
| `decamelize` | `4.0.0` | `MIT` |
| `deep-eql` | `4.1.4` | `MIT` |
| `delay` | `5.0.0` | `MIT` |
| `delayed-stream` | `1.0.0` | `MIT` |
| `diff` | `5.0.0` | `BSD-3-Clause` |
| `dunder-proto` | `1.0.1` | `MIT` |
| `emoji-regex` | `8.0.0` | `MIT` |
| `es-define-property` | `1.0.1` | `MIT` |
| `es-errors` | `1.3.0` | `MIT` |
| `es-object-atoms` | `1.1.1` | `MIT` |
| `es-set-tostringtag` | `2.1.0` | `MIT` |
| `es6-promise` | `4.2.8` | `MIT` |
| `es6-promisify` | `5.0.0` | `MIT` |
| `escalade` | `3.2.0` | `MIT` |
| `escape-string-regexp` | `4.0.0` | `MIT` |
| `eventemitter3` | `4.0.7` | `MIT` |
| `eyes` | `0.1.8` | `NOT SPECIFIED` |
| `fast-stable-stringify` | `1.0.0` | `MIT` |
| `fastestsmallesttextencoderdecoder` | `1.0.22` | `CC0-1.0` |
| `file-uri-to-path` | `1.0.0` | `MIT` |
| `fill-range` | `7.1.1` | `MIT` |
| `find-up` | `5.0.0` | `MIT` |
| `flat` | `5.0.2` | `BSD-3-Clause` |
| `follow-redirects` | `1.16.0` | `MIT` |
| `form-data` | `4.0.5` | `MIT` |
| `fs.realpath` | `1.0.0` | `ISC` |
| `function-bind` | `1.1.2` | `MIT` |
| `get-caller-file` | `2.0.5` | `ISC` |
| `get-func-name` | `2.0.2` | `MIT` |
| `get-intrinsic` | `1.3.0` | `MIT` |
| `get-proto` | `1.0.1` | `MIT` |
| `glob` | `7.2.0` | `ISC` |
| `glob-parent` | `5.1.2` | `ISC` |
| `glob/node_modules/minimatch` | `3.1.2` | `ISC` |
| `gopd` | `1.2.0` | `MIT` |
| `growl` | `1.10.5` | `MIT` |
| `has-flag` | `4.0.0` | `MIT` |
| `has-symbols` | `1.1.0` | `MIT` |
| `has-tostringtag` | `1.0.2` | `MIT` |
| `hasown` | `2.0.3` | `MIT` |
| `he` | `1.2.0` | `MIT` |
| `humanize-ms` | `1.2.1` | `MIT` |
| `ieee754` | `1.2.1` | `BSD-3-Clause` |
| `inflight` | `1.0.6` | `ISC` |
| `inherits` | `2.0.4` | `ISC` |
| `is-binary-path` | `2.1.0` | `MIT` |
| `is-extglob` | `2.1.1` | `MIT` |
| `is-fullwidth-code-point` | `3.0.0` | `MIT` |
| `is-glob` | `4.0.3` | `MIT` |
| `is-number` | `7.0.0` | `MIT` |
| `is-plain-obj` | `2.1.0` | `MIT` |
| `is-unicode-supported` | `0.1.0` | `MIT` |
| `isexe` | `2.0.0` | `ISC` |
| `isomorphic-ws` | `4.0.1` | `MIT` |
| `jayson` | `4.2.0` | `MIT` |
| `jayson/node_modules/@types/node` | `12.20.55` | `MIT` |
| `js-yaml` | `4.1.0` | `MIT` |
| `json-stringify-safe` | `5.0.1` | `ISC` |
| `json5` | `1.0.2` | `MIT` |
| `locate-path` | `6.0.0` | `MIT` |
| `log-symbols` | `4.1.0` | `MIT` |
| `loupe` | `2.3.7` | `MIT` |
| `make-error` | `1.3.6` | `ISC` |
| `math-intrinsics` | `1.1.0` | `MIT` |
| `mime-db` | `1.52.0` | `MIT` |
| `mime-types` | `2.1.35` | `MIT` |
| `minimatch` | `4.2.1` | `ISC` |
| `minimist` | `1.2.8` | `MIT` |
| `mkdirp` | `0.5.6` | `MIT` |
| `mocha` | `9.2.2` | `MIT` |
| `ms` | `2.1.3` | `MIT` |
| `nanoid` | `3.3.1` | `MIT` |
| `node-fetch` | `2.7.0` | `MIT` |
| `node-gyp-build` | `4.8.4` | `MIT` |
| `normalize-path` | `3.0.0` | `MIT` |
| `once` | `1.4.0` | `ISC` |
| `p-limit` | `3.1.0` | `MIT` |
| `p-locate` | `5.0.0` | `MIT` |
| `pako` | `2.1.0` | `(MIT AND Zlib)` |
| `path-exists` | `4.0.0` | `MIT` |
| `path-is-absolute` | `1.0.1` | `MIT` |
| `pathval` | `1.1.1` | `MIT` |
| `picomatch` | `2.3.1` | `MIT` |
| `prettier` | `2.8.8` | `MIT` |
| `proxy-from-env` | `2.1.0` | `MIT` |
| `randombytes` | `2.1.0` | `MIT` |
| `readdirp` | `3.6.0` | `MIT` |
| `require-directory` | `2.1.1` | `MIT` |
| `rpc-websockets` | `9.1.1` | `LGPL-3.0-only` |
| `rpc-websockets/node_modules/@types/ws` | `8.18.1` | `MIT` |
| `rpc-websockets/node_modules/eventemitter3` | `5.0.1` | `MIT` |
| `rpc-websockets/node_modules/ws` | `8.18.2` | `MIT` |
| `safe-buffer` | `5.2.1` | `MIT` |
| `serialize-javascript` | `6.0.0` | `BSD-3-Clause` |
| `source-map` | `0.6.1` | `BSD-3-Clause` |
| `source-map-support` | `0.5.21` | `MIT` |
| `stream-chain` | `2.2.5` | `BSD-3-Clause` |
| `stream-json` | `1.9.1` | `BSD-3-Clause` |
| `string-width` | `4.2.3` | `MIT` |
| `strip-ansi` | `6.0.1` | `MIT` |
| `strip-bom` | `3.0.0` | `MIT` |
| `strip-json-comments` | `3.1.1` | `MIT` |
| `superstruct` | `0.15.5` | `MIT` |
| `supports-color` | `8.1.1` | `MIT` |
| `text-encoding-utf-8` | `1.0.2` | `NOT SPECIFIED` |
| `to-regex-range` | `5.0.1` | `MIT` |
| `toml` | `3.0.0` | `MIT` |
| `tr46` | `0.0.3` | `MIT` |
| `ts-mocha` | `10.1.0` | `MIT` |
| `ts-node` | `7.0.1` | `MIT` |
| `ts-node/node_modules/diff` | `3.5.0` | `BSD-3-Clause` |
| `tsconfig-paths` | `3.15.0` | `MIT` |
| `tslib` | `2.8.1` | `0BSD` |
| `type-detect` | `4.1.0` | `MIT` |
| `typescript` | `5.8.3` | `Apache-2.0` |
| `undici-types` | `6.21.0` | `MIT` |
| `utf-8-validate` | `5.0.10` | `MIT` |
| `uuid` | `8.3.2` | `MIT` |
| `webidl-conversions` | `3.0.1` | `BSD-2-Clause` |
| `whatwg-url` | `5.0.0` | `MIT` |
| `which` | `2.0.2` | `ISC` |
| `workerpool` | `6.2.0` | `Apache-2.0` |
| `wrap-ansi` | `7.0.0` | `MIT` |
| `wrappy` | `1.0.2` | `ISC` |
| `ws` | `7.5.10` | `MIT` |
| `y18n` | `5.0.8` | `ISC` |
| `yaml` | `2.8.4` | `ISC` |
| `yargs` | `16.2.0` | `MIT` |
| `yargs-parser` | `20.2.4` | `ISC` |
| `yargs-unparser` | `2.0.0` | `MIT` |
| `yargs/node_modules/yargs-parser` | `20.2.9` | `ISC` |
| `yn` | `2.0.0` | `MIT` |
| `yocto-queue` | `0.1.0` | `MIT` |

</details>
## Appendix B — Rust Cargo.lock inventory (exact snapshot)

**The following is not a Rust license table.** It is an exhaustive list of crates and versions read from the archived lockfile. The lockfile does not store each crate’s license, so no license has been invented for unverified crates. License findings for selected direct crates are documented in the main Rust section above.

<details>
<summary><strong>Registry crates</strong> — 221 exact locked package versions (click to expand)</summary>
| Crate | Version |
| --- | --- |
| `ahash` | `0.8.12` |
| `aho-corasick` | `1.1.4` |
| `anchor-attribute-access-control` | `0.31.1` |
| `anchor-attribute-account` | `0.31.1` |
| `anchor-attribute-constant` | `0.31.1` |
| `anchor-attribute-error` | `0.31.1` |
| `anchor-attribute-event` | `0.31.1` |
| `anchor-attribute-program` | `0.31.1` |
| `anchor-derive-accounts` | `0.31.1` |
| `anchor-derive-serde` | `0.31.1` |
| `anchor-derive-space` | `0.31.1` |
| `anchor-lang` | `0.31.1` |
| `anchor-lang-idl` | `0.1.2` |
| `anchor-lang-idl-spec` | `0.1.0` |
| `anchor-syn` | `0.31.1` |
| `anyhow` | `1.0.102` |
| `arrayref` | `0.3.9` |
| `arrayvec` | `0.7.6` |
| `autocfg` | `1.4.0` |
| `base64` | `0.12.3` |
| `base64` | `0.21.7` |
| `base64` | `0.22.1` |
| `bincode` | `1.3.3` |
| `bitflags` | `2.9.1` |
| `blake3` | `1.8.2` |
| `block-buffer` | `0.10.4` |
| `block-buffer` | `0.9.0` |
| `borsh` | `0.10.4` |
| `borsh` | `1.5.7` |
| `borsh-derive` | `0.10.4` |
| `borsh-derive` | `1.5.7` |
| `borsh-derive-internal` | `0.10.4` |
| `borsh-schema-derive-internal` | `0.10.4` |
| `bs58` | `0.5.1` |
| `bumpalo` | `3.17.0` |
| `bv` | `0.11.1` |
| `bytemuck` | `1.23.0` |
| `bytemuck_derive` | `1.8.1` |
| `byteorder` | `1.5.0` |
| `cargo_toml` | `0.19.2` |
| `cc` | `1.2.23` |
| `cfg-if` | `1.0.0` |
| `cfg_aliases` | `0.2.1` |
| `console_error_panic_hook` | `0.1.7` |
| `console_log` | `0.2.2` |
| `constant_time_eq` | `0.3.1` |
| `cpufeatures` | `0.2.17` |
| `crunchy` | `0.2.3` |
| `crypto-common` | `0.1.6` |
| `curve25519-dalek` | `4.1.3` |
| `curve25519-dalek-derive` | `0.1.1` |
| `digest` | `0.10.7` |
| `digest` | `0.9.0` |
| `equivalent` | `1.0.2` |
| `fast-math` | `0.1.1` |
| `feature-probe` | `0.1.1` |
| `fiat-crypto` | `0.2.9` |
| `five8` | `0.2.1` |
| `five8_const` | `0.1.4` |
| `five8_core` | `0.1.2` |
| `generic-array` | `0.14.7` |
| `getrandom` | `0.1.16` |
| `getrandom` | `0.2.16` |
| `hashbrown` | `0.13.2` |
| `hashbrown` | `0.15.2` |
| `heck` | `0.3.3` |
| `hex` | `0.4.3` |
| `ieee754` | `0.2.6` |
| `indexmap` | `2.9.0` |
| `itoa` | `1.0.18` |
| `js-sys` | `0.3.77` |
| `keccak` | `0.1.5` |
| `lazy_static` | `1.5.0` |
| `libc` | `0.2.172` |
| `libsecp256k1` | `0.6.0` |
| `libsecp256k1-core` | `0.2.2` |
| `libsecp256k1-gen-ecmult` | `0.2.1` |
| `libsecp256k1-gen-genmult` | `0.2.1` |
| `lock_api` | `0.4.12` |
| `log` | `0.4.27` |
| `memchr` | `2.7.4` |
| `memoffset` | `0.9.1` |
| `num` | `0.4.3` |
| `num-bigint` | `0.4.6` |
| `num-complex` | `0.4.6` |
| `num-derive` | `0.4.2` |
| `num-integer` | `0.1.46` |
| `num-iter` | `0.1.45` |
| `num-rational` | `0.4.2` |
| `num-traits` | `0.2.19` |
| `once_cell` | `1.21.3` |
| `opaque-debug` | `0.3.1` |
| `parking_lot` | `0.12.3` |
| `parking_lot_core` | `0.9.10` |
| `ppv-lite86` | `0.2.21` |
| `proc-macro-crate` | `0.1.5` |
| `proc-macro-crate` | `3.3.0` |
| `proc-macro2` | `1.0.95` |
| `pyth-solana-receiver-sdk` | `0.6.0` |
| `pythnet-sdk` | `2.3.1` |
| `quote` | `1.0.40` |
| `rand` | `0.7.3` |
| `rand` | `0.8.5` |
| `rand_chacha` | `0.2.2` |
| `rand_chacha` | `0.3.1` |
| `rand_core` | `0.5.1` |
| `rand_core` | `0.6.4` |
| `rand_hc` | `0.2.0` |
| `redox_syscall` | `0.5.12` |
| `regex` | `1.12.3` |
| `regex-automata` | `0.4.14` |
| `regex-syntax` | `0.8.10` |
| `rustc_version` | `0.4.1` |
| `rustversion` | `1.0.20` |
| `ryu` | `1.0.23` |
| `scopeguard` | `1.2.0` |
| `semver` | `1.0.26` |
| `serde` | `1.0.219` |
| `serde_bytes` | `0.11.17` |
| `serde_derive` | `1.0.219` |
| `serde_json` | `1.0.140` |
| `serde_spanned` | `0.6.9` |
| `sha2` | `0.10.9` |
| `sha2` | `0.9.9` |
| `sha3` | `0.10.8` |
| `shlex` | `1.3.0` |
| `slow_primes` | `0.1.14` |
| `smallvec` | `1.15.0` |
| `solana-account` | `2.2.1` |
| `solana-account-info` | `2.2.1` |
| `solana-address-lookup-table-interface` | `2.2.2` |
| `solana-atomic-u64` | `2.2.1` |
| `solana-big-mod-exp` | `2.2.1` |
| `solana-bincode` | `2.2.1` |
| `solana-blake3-hasher` | `2.2.1` |
| `solana-borsh` | `2.2.1` |
| `solana-clock` | `2.2.2` |
| `solana-cpi` | `2.2.1` |
| `solana-decode-error` | `2.3.0` |
| `solana-define-syscall` | `2.3.0` |
| `solana-epoch-rewards` | `2.2.1` |
| `solana-epoch-schedule` | `2.2.1` |
| `solana-example-mocks` | `2.2.1` |
| `solana-feature-gate-interface` | `2.2.2` |
| `solana-fee-calculator` | `2.2.1` |
| `solana-hash` | `2.3.0` |
| `solana-instruction` | `2.3.0` |
| `solana-instructions-sysvar` | `2.2.2` |
| `solana-keccak-hasher` | `2.2.1` |
| `solana-last-restart-slot` | `2.2.1` |
| `solana-loader-v2-interface` | `2.2.1` |
| `solana-loader-v3-interface` | `5.0.0` |
| `solana-loader-v4-interface` | `2.2.1` |
| `solana-message` | `2.4.0` |
| `solana-msg` | `2.2.1` |
| `solana-native-token` | `2.2.2` |
| `solana-nonce` | `2.2.1` |
| `solana-program` | `2.3.0` |
| `solana-program-entrypoint` | `2.2.1` |
| `solana-program-error` | `2.2.2` |
| `solana-program-memory` | `2.2.1` |
| `solana-program-option` | `2.2.1` |
| `solana-program-pack` | `2.2.1` |
| `solana-pubkey` | `2.4.0` |
| `solana-rent` | `2.2.1` |
| `solana-sanitize` | `2.2.1` |
| `solana-sdk-ids` | `2.2.1` |
| `solana-sdk-macro` | `2.2.1` |
| `solana-secp256k1-recover` | `2.2.1` |
| `solana-serde-varint` | `2.2.2` |
| `solana-serialize-utils` | `2.2.1` |
| `solana-sha256-hasher` | `2.2.1` |
| `solana-short-vec` | `2.2.1` |
| `solana-slot-hashes` | `2.2.1` |
| `solana-slot-history` | `2.2.1` |
| `solana-stable-layout` | `2.2.1` |
| `solana-stake-interface` | `1.2.1` |
| `solana-system-interface` | `1.0.0` |
| `solana-sysvar` | `2.2.2` |
| `solana-sysvar-id` | `2.2.1` |
| `solana-transaction-error` | `2.2.1` |
| `solana-vote-interface` | `2.2.5` |
| `subtle` | `2.6.1` |
| `syn` | `1.0.109` |
| `syn` | `2.0.117` |
| `thiserror` | `1.0.69` |
| `thiserror` | `2.0.12` |
| `thiserror-impl` | `1.0.69` |
| `thiserror-impl` | `2.0.12` |
| `tinyvec` | `1.9.0` |
| `tinyvec_macros` | `0.1.1` |
| `toml` | `0.5.11` |
| `toml` | `0.8.22` |
| `toml_datetime` | `0.6.9` |
| `toml_edit` | `0.22.26` |
| `toml_write` | `0.1.2` |
| `typenum` | `1.18.0` |
| `unicode-ident` | `1.0.18` |
| `unicode-segmentation` | `1.12.0` |
| `version_check` | `0.9.5` |
| `wasi` | `0.11.0+wasi-snapshot-preview1` |
| `wasi` | `0.9.0+wasi-snapshot-preview1` |
| `wasm-bindgen` | `0.2.100` |
| `wasm-bindgen-backend` | `0.2.100` |
| `wasm-bindgen-macro` | `0.2.100` |
| `wasm-bindgen-macro-support` | `0.2.100` |
| `wasm-bindgen-shared` | `0.2.100` |
| `web-sys` | `0.3.77` |
| `windows-targets` | `0.52.6` |
| `windows_aarch64_gnullvm` | `0.52.6` |
| `windows_aarch64_msvc` | `0.52.6` |
| `windows_i686_gnu` | `0.52.6` |
| `windows_i686_gnullvm` | `0.52.6` |
| `windows_i686_msvc` | `0.52.6` |
| `windows_x86_64_gnu` | `0.52.6` |
| `windows_x86_64_gnullvm` | `0.52.6` |
| `windows_x86_64_msvc` | `0.52.6` |
| `winnow` | `0.7.10` |
| `zerocopy` | `0.8.25` |
| `zerocopy-derive` | `0.8.25` |
| `zeroize` | `1.8.1` |

</details>
Local workspace members in Cargo.lock (these are SHiNE programs, not third-party crate notices):

- `shine_login_guard@0.1.0`
- `shine_payments@0.2.0`
- `shine_users@0.1.0`

## Appendix C — upstream reference locations

- Twemoji graphics: https://github.com/twitter/twemoji
- Twemoji license: https://creativecommons.org/licenses/by/4.0/
- QR Code Generator: http://www.d-project.com/
- Solana Web3.js: https://github.com/solana-foundation/solana-web3.js
- Noble curves: https://github.com/paulmillr/noble-curves
- Noble hashes: https://github.com/paulmillr/noble-hashes
- Turbo SDK: https://github.com/ardriveapp/turbo-sdk
- Arweave JS v1.15.7 package metadata: https://app.unpkg.com/arweave%401.15.7/files/package.json
- Anchor JS v0.31.1 package metadata: https://app.unpkg.com/%40coral-xyz/anchor%400.31.1/files/package.json
- Anchor Rust v0.31.1 source manifest: https://docs.rs/crate/anchor-lang/0.31.1/source/Cargo.toml.orig
- Solana Rust v2.3.0 source manifest: https://docs.rs/crate/solana-program/2.3.0/source/Cargo.toml
- Pyth SDK repository: https://github.com/pyth-network/pyth-crosschain
- Metaplex Token Metadata: https://github.com/metaplex-foundation/mpl-token-metadata
- text-encoding-utf-8 source license: https://github.com/arv/text-encoding-utf-8/blob/master/LICENSE.md
- OkHttp 4.12.0 Maven metadata: https://central.sonatype.com/artifact/com.squareup.okhttp3/okhttp/4.12.0
- Gradle: https://github.com/gradle/gradle/blob/master/LICENSE
- Python cryptography: https://pypi.org/project/cryptography/
- Python websockets: https://pypi.org/project/websockets/
- Python requests: https://pypi.org/project/requests/
- arweave-python-client: https://pypi.org/project/arweave-python-client/

---

This file documents third-party copyright and license information only. It is not the SHiNE project license and does not supersede the original license text of any upstream software or asset.

