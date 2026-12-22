# Agenda assistida por IA

Agenda desktop para Windows 10/11 com assistente em linguagem natural (pt-BR). Futuramente também terá app de celular.

## Regras do projeto

- **Java é a linguagem principal (exigência do dono).** Outra linguagem só como complemento, quando for realmente necessária.
- Textos de interface, comentários e Javadoc em **português do Brasil**.
- `core` não pode importar JavaFX/AWT/Swing/JDBC: é o código que o app de celular vai reaproveitar. O hookify bloqueia isso (`.claude/hookify.*.local.md`).
- O repositório no GitHub é **público**: nunca gravar chaves de API, tokens ou bancos `.db`.

## Comandos

```powershell
.\mvnw.cmd install                     # compila os 3 módulos e roda todos os testes
.\mvnw.cmd -pl core test               # só os testes do interpretador/executor
java -jar desktop\target\agenda-ia.jar # roda o app (depois do install)
.\scripts\empacotar.ps1                # gera dist\AgendaIA\AgendaIA.exe (jpackage, Java embutido)
java -jar server\target\agenda-server.jar 8787   # servidor de sincronização
```

O Maven não está instalado globalmente: use sempre o wrapper `mvnw`/`mvnw.cmd`. Compila com `--release 21`.

## Arquitetura

- `core`: `Event` (record imutável; exclusão = lápide `deleted=true`; `updatedAt` resolve conflitos), `EventStore`, `SyncProtocol`, assistentes e `CommandExecutor`.
  - `LocalAssistant`: parser de regras em pt-BR. Trabalha sobre o texto normalizado (`TextUtil.normalize` mantém posições 1:1 com o original) e "consome" trechos (verbo, data, hora) para sobrar o título.
  - `ClaudeAssistant`: SDK oficial `com.anthropic:anthropic-java`, endpoint beta com saída estruturada (`outputConfig(Reply.class, Effort.LOW)`) e `fallbacksDefault()`. Modelo padrão `claude-opus-5-5`.
  - `FallbackAssistant`: tenta o Claude e cai no offline em qualquer falha.
- `desktop`: `AgendaApp` (ciclo de vida), `Launcher` (main fora da classe `Application` para o JavaFX rodar no classpath), `ui/*`, `data/EventRepository` (SQLite, flag `dirty` = pendente de envio), `sync/SyncService`, `system/*` (bandeja, lembretes, início com o Windows via `HKCU\...\Run`, instância única pela porta 47613).
- `server`: `SyncServer` (JDK `HttpServer`) + `ServerStore` (SQLite). Revisão crescente por alteração; o cliente pede "tudo depois do cursor X". O token Bearer (≥16 caracteres) identifica a conta, e só o hash SHA-256 é guardado.

## Desenvolvimento

- Dados do app ficam em `%APPDATA%\AgendaIA` (`agenda.db`, `settings.properties`). Para testar sem mexer nos dados reais, use `-Dagenda.home=<pasta>`.
- Capturar a tela sem interação: `-Dagenda.demo=true -Dagenda.snapshot=saida.png "-Dagenda.demoAsk=marque ..."` (veja `DevTools`).
- O início com o Windows só é registrado quando o app roda empacotado (`jpackage.app-path`). Não registre a partir do ambiente de desenvolvimento.
- No Windows PowerShell 5.1, avisos que Java/Maven escrevem no stderr viram erro se `$ErrorActionPreference = 'Stop'`. Os scripts usam `Continue` e conferem `$LASTEXITCODE`.
- Versões: JavaFX 21.0.5, AtlantaFX 2.0.1, Ikonli 12.3.1, sqlite-jdbc 3.47.1.0, anthropic-java 3.24.0. O Jackson fica fixo em 2.18.13 para casar com o SDK da Anthropic.
