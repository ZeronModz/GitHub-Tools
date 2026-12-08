# TextMate grammars + themes shipped with GitHub Tools

Grammars are vendored (not downloaded at runtime) so highlighting
works offline. All are MIT-licensed unless noted.

## Grammars (VS Code core, microsoft/vscode, MIT)

Fetched 2026-12-08 from `microsoft/vscode` `main` branch
(`extensions/<name>/syntaxes/`), scope names verified against the
files themselves:

| Language | File | Scope |
|---|---|---|
| C | `c/syntaxes/c.tmLanguage.json` | `source.c` |
| C++ | `cpp/syntaxes/cpp.tmLanguage.json` | `source.cpp` |
| CSS | `css/syntaxes/css.tmLanguage.json` | `source.css` |
| HTML | `html/syntaxes/html.tmLanguage.json` | `text.html.basic` |
| Java | `java/syntaxes/java.tmLanguage.json` | `source.java` |
| JavaScript | `javascript/syntaxes/JavaScript.tmLanguage.json` | `source.js` |
| JSON | `json/syntaxes/JSON.tmLanguage.json` | `source.json` |
| Markdown | `markdown/syntaxes/markdown.tmLanguage.json` | `text.html.markdown` |
| Python | `python/syntaxes/MagicPython.tmLanguage.json` | `source.python` |
| Shell | `shell/syntaxes/shell-unix-bash.tmLanguage.json` | `source.shell` |
| TypeScript | `typescript/syntaxes/TypeScript.tmLanguage.json` | `source.ts` |
| XML | `xml/syntaxes/xml.tmLanguage.json` | `text.xml` |
| YAML | `yaml/syntaxes/yaml.tmLanguage.json` | `source.yaml` |

## Kotlin (fwcd/vscode-kotlin, MIT)

- `kotlin/syntaxes/kotlin.tmLanguage.json` — scope `source.kotlin`,
  from `fwcd/vscode-kotlin` `master`.

## Themes

- `material-light.json` / `material-dark.json` — small VS Code
  themes generated from the app's Material 3 seed palette
  (Purple baseline). The editor chrome (background, line numbers,
  selection) is overridden live from the running Material
  `ColorScheme` in `SoraSetup.buildSoraScheme`; only the token
  colors come from these static files.

## Additional grammars (VS Code core, microsoft/vscode, MIT)

Fetched 2026-12-08 from `microsoft/vscode` `main` branch
(`extensions/<name>/syntaxes/`), scope names verified against the
files themselves. Two files use different names than the
extension: `bat` ships `batchfile.tmLanguage.json`, `vb` ships
`asp-vb-net.tmLanguage.json`. `properties` is skipped — the
extension no longer exists in `microsoft/vscode` `main`.

| Language | File | Scope |
|---|---|---|
| Batch | `bat/syntaxes/batchfile.tmLanguage.json` | `source.batchfile` |
| C# | `csharp/syntaxes/csharp.tmLanguage.json` | `source.cs` |
| Clojure | `clojure/syntaxes/clojure.tmLanguage.json` | `source.clojure` |
| CoffeeScript | `coffeescript/syntaxes/coffeescript.tmLanguage.json` | `source.coffee` |
| Diff | `diff/syntaxes/diff.tmLanguage.json` | `source.diff` |
| Dockerfile | `dockerfile/syntaxes/docker.tmLanguage.json` | `source.dockerfile` |
| F# | `fsharp/syntaxes/fsharp.tmLanguage.json` | `source.fsharp` |
| Go | `go/syntaxes/go.tmLanguage.json` | `source.go` |
| Groovy | `groovy/syntaxes/groovy.tmLanguage.json` | `source.groovy` |
| Handlebars | `handlebars/syntaxes/Handlebars.tmLanguage.json` | `text.html.handlebars` |
| INI | `ini/syntaxes/ini.tmLanguage.json` | `source.ini` |
| JavaScript (JSX) | `jsx/syntaxes/JavaScriptReact.tmLanguage.json` | `source.js.jsx` |
| JSON with Comments | `jsonc/syntaxes/JSONC.tmLanguage.json` | `source.json.comments` |
| Julia | `julia/syntaxes/julia.tmLanguage.json` | `source.julia` |
| LaTeX | `latex/syntaxes/LaTeX.tmLanguage.json` | `text.tex.latex` |
| Less | `less/syntaxes/less.tmLanguage.json` | `source.css.less` |
| Log | `log/syntaxes/log.tmLanguage.json` | `text.log` |
| Lua | `lua/syntaxes/lua.tmLanguage.json` | `source.lua` |
| Makefile | `makefile/syntaxes/make.tmLanguage.json` | `source.makefile` |
| Objective-C | `objective-c/syntaxes/objective-c.tmLanguage.json` | `source.objc` |
| Perl | `perl/syntaxes/perl.tmLanguage.json` | `source.perl` |
| PHP | `php/syntaxes/php.tmLanguage.json` | `source.php` |
| PowerShell | `powershell/syntaxes/powershell.tmLanguage.json` | `source.powershell` |
| Pug | `pug/syntaxes/pug.tmLanguage.json` | `text.pug` |
| R | `r/syntaxes/r.tmLanguage.json` | `source.r` |
| Ruby | `ruby/syntaxes/ruby.tmLanguage.json` | `source.ruby` |
| Rust | `rust/syntaxes/rust.tmLanguage.json` | `source.rust` |
| SCSS | `scss/syntaxes/scss.tmLanguage.json` | `source.css.scss` |
| ShaderLab | `shaderlab/syntaxes/shaderlab.tmLanguage.json` | `source.shaderlab` |
| SQL | `sql/syntaxes/sql.tmLanguage.json` | `source.sql` |
| Swift | `swift/syntaxes/swift.tmLanguage.json` | `source.swift` |
| TypeScript (TSX) | `tsx/syntaxes/TypeScriptReact.tmLanguage.json` | `source.tsx` |
| VB.NET | `vb/syntaxes/asp-vb-net.tmLanguage.json` | `source.asp.vb.net` |

## Community grammars (not in VS Code core)

Fetched 2026-12-08 from the canonical extension repos / the
published VS Code Marketplace VSIX where the repo ships no
grammar. Scope names verified against the files themselves.
Nothing in this round was skipped — all 20 requested languages
landed (plus HCL, which comes with the Terraform grammar).

Notes:
- `terraform` / `hcl`: the files are named
  `.tmGrammar.json` (same JSON TextMate format) and are
  generated at build time, so they come from the published
  `hashicorp.terraform` VSIX, not the repo.
- `dart`, `solidity`: the repos ship no grammar file; the
  grammars come from the published VSIX
  (`Dart-Code.dart-code` → `syntaxes/dart.json`,
  `NomicFoundation.hardhat-solidity` →
  `syntaxes/solidity.json`). Dart-Code and Hardhat dropped
  their in-repo TextMate grammars and rely on semantic
  highlighting from their language servers.
- Converted from upstream `.tmLanguage` plist (no JSON
  published upstream; converted with Python `plistlib`,
  content unchanged): `cmake`, `nginx`, `erlang`,
  `cython` (leading autogenerated comment stripped first),
  `haskell` (from `textmate/haskell.tmbundle` — the
  `justinwoo/vscode-haskell` repo and its marketplace
  extension are gone).
- `graphql`, `elm`, `ocaml`, `nim`, `crystal`, `elixir`
  are shipped by their repos as plain `.json` TextMate
  grammars (not `.tmLanguage.json`).

| Language | File | Scope | Source |
|---|---|---|---|
| Assembly (x86) | `assembly/syntaxes/asm.tmLanguage.json` | `source.x86asm-intel` | `corrosion-language/asm-vscode` (MIT) |
| CMake | `cmake/syntaxes/CMake.tmLanguage.json` | `source.cmake` | `twxs/vs.language.cmake` (MIT), converted from plist |
| Crystal | `crystal/syntaxes/crystal.json` | `source.crystal` | `crystal-lang-tools/vscode-crystal-lang` (MIT) |
| Cython | `cython/syntaxes/Cython.tmLanguage.json` | `source.cython` | `guyskk/language-cython-for-vscode` (MIT), converted from plist |
| Dart | `dart/syntaxes/dart.json` | `source.dart` | `Dart-Code.dart-code` VSIX |
| Elixir | `elixir/syntaxes/elixir.json` | `source.elixir` | `elixir-lsp/vscode-elixir-ls` (MIT) |
| Elm | `elm/syntaxes/elm-syntax.json` | `source.elm` | `elm-tooling/elm-language-client-vscode` (MIT) |
| Erlang | `erlang/syntaxes/erlang.tmLanguage.json` | `source.erlang` | `yuce/erlang-vscode` (MIT), converted from plist |
| GraphQL | `graphql/syntaxes/graphql.json` | `source.graphql` | `graphql/vscode-graphql` (MIT) |
| Haskell | `haskell/syntaxes/Haskell.tmLanguage.json` | `source.haskell` | `textmate/haskell.tmbundle` (MIT), converted from plist |
| HCL | `terraform/syntaxes/hcl.tmGrammar.json` | `source.hcl` | `hashicorp.terraform` VSIX |
| Nginx | `nginx/syntaxes/nginx.tmLanguage.json` | `source.nginx` | `ahmadalli/vscode-nginx-conf` (MIT), converted from plist |
| Nim | `nim/syntaxes/nim.json` | `source.nim` | `nim-lang/vscode-nim` (MIT) |
| OCaml | `ocaml/syntaxes/ocaml.json` | `source.ocaml` | `ocamllabs/vscode-ocaml-platform` (MIT) |
| Protocol Buffers | `proto/syntaxes/proto3.tmLanguage.json` | `source.proto` | `zxh0/vscode-proto3` (MIT) |
| Scala | `scala/syntaxes/Scala.tmLanguage.json` | `source.scala` | `scala/vscode-scala-syntax` (MIT) |
| Solidity | `solidity/syntaxes/solidity.json` | `source.solidity` | `NomicFoundation.hardhat-solidity` VSIX |
| Terraform | `terraform/syntaxes/terraform.tmGrammar.json` | `source.hcl.terraform` | `hashicorp.terraform` VSIX |
| TOML | `toml/syntaxes/toml.tmLanguage.json` | `source.toml` | `tamasfe/taplo` (MIT) |
| Vue | `vue/syntaxes/vue.tmLanguage.json` | `source.vue` | `vuejs/vetur` (MIT) |
| Zig | `zig/syntaxes/zig.tmLanguage.json` | `source.zig` | `ziglang/vscode-zig` (MIT) |
