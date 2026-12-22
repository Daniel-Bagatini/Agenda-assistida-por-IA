# Agenda assistida por IA

Agenda para Windows 10/11 feita em **Java 21**. Ela inicia junto com o Windows, fica na bandeja do sistema e
entende pedidos escritos em português: basta digitar *"marque reunião dia 25 às 14h com a empresa"* e o
compromisso é criado.

![Tela no tema claro](docs/img/tela-clara.png)

![Tela no tema escuro](docs/img/tela-escura.png)

## Funcionalidades

- **Agenda completa:** calendário mensal, compromissos do dia, criar/editar/excluir, dia inteiro ou com
  horário, local, notas e lembrete (notificação do Windows antes do horário).
- **Assistente em linguagem natural** na barra inferior ("Posso ajudar em algo?"):
  - criar: *"marque dentista amanhã às 9h30"*, *"agende consulta 10/01 das 14h às 15h30"*
  - alterar: *"mude a reunião para dia 26 às 10h"*
  - excluir: *"desmarque a reunião com a empresa"*
  - consultar: *"o que tenho na sexta?"*
- **Duas IAs, com troca automática:**
  - **Claude** (online, da Anthropic): entende frases livres e complexas.
  - **Assistente offline** (regras em português): sempre disponível, sem internet e sem custo. É usado
    automaticamente quando não há chave, conexão ou quando a IA online falha.
- **Funciona offline + sincroniza:** os dados ficam num banco SQLite no computador. Com um servidor de
  sincronização configurado, as alterações são enviadas e baixadas a cada minuto. Sem internet, elas ficam
  pendentes e são enviadas assim que a conexão volta.
- **Segundo plano:** inicia com o Windows minimizada na bandeja (perto do relógio). Fechar a janela só a
  esconde, e "Sair" fica no menu do ícone. Só uma instância roda por vez.
- Tema claro/escuro, interface moderna (JavaFX + AtlantaFX + ícones Feather).

## Estrutura

| Módulo | Conteúdo |
|---|---|
| `core` | Modelo (`Event`), protocolo de sincronização, assistentes (`LocalAssistant`, `ClaudeAssistant`, `FallbackAssistant`) e `CommandExecutor`. Não depende de interface, então pode ser reaproveitado no celular. |
| `desktop` | App JavaFX: telas, banco local SQLite, cliente de sincronização, bandeja, lembretes, início com o Windows. |
| `server` | Servidor de sincronização (HTTP + JSON, SQLite, sem frameworks). |

## Como rodar

Requisitos: JDK 21 ou mais novo. O Maven vem pelo wrapper (`mvnw.cmd`).

```powershell
.\mvnw.cmd install
java -jar desktop\target\agenda-ia.jar
```

### Gerar o executável do Windows

```powershell
.\scripts\empacotar.ps1
```

O comando gera `dist\AgendaIA\AgendaIA.exe` com o Java embutido, sem precisar de Java instalado. Na primeira
execução, o app se registra para iniciar com o Windows (dá para desligar em Configurações). Para gerar um
**instalador** (`-Tipo exe` ou `-Tipo msi`), instale antes o [WiX Toolset](https://wixtoolset.org).

## Configurar a IA (Claude)

Abra **Configurações** (ícone de engrenagem) e escolha uma das opções:

1. **Login no Console da Anthropic** (recomendado, sem criar chave): instale a CLI `ant` e rode
   `ant auth login` no terminal. Isso abre o navegador para entrar na sua conta do
   [Claude Console](https://platform.claude.com), que é separada do claude.ai.
2. **Chave da API:** crie uma chave no Console e cole em Configurações → *Chave da API*, ou defina a
   variável de ambiente `ANTHROPIC_API_KEY`.

O modelo padrão é o `claude-opus-5-5`. Em Configurações dá para trocar por `claude-haiku-5-5`, que é bem mais
barato e suficiente para pedidos simples de agenda. O uso da API é cobrado por token. Sem configuração
nenhuma, o assistente offline continua funcionando.

Detalhes técnicos: o pedido usa **saída estruturada** (o modelo devolve um JSON validado com a ação, a data e
os horários), esforço `low` para responder rápido e *fallback* no servidor caso o modelo recuse o pedido.

## Sincronização online

1. Rode o servidor num computador ou serviço acessível pela internet:
   ```powershell
   java -jar server\target\agenda-server.jar 8787
   ```
   ou, com Docker: `docker build -f server/Dockerfile -t agenda-ia-server .`
2. Em cada aparelho, abra **Configurações → Sincronização online**, informe o endereço do servidor e use o
   **mesmo token** (o botão *Gerar* cria um token aleatório).

O token identifica a conta: o servidor guarda só o hash dele e separa os dados de cada token. Em produção,
publique o servidor atrás de **HTTPS**. Conflitos são resolvidos por "a última alteração vence".

## Testes

```powershell
.\mvnw.cmd test
```

Os testes cobrem o interpretador em português, a execução dos comandos e a sincronização entre dois
"computadores", inclusive um período offline.

## Próximos passos

- App de celular reaproveitando o módulo `core` (Android nativo em Java, ou JavaFX mobile com Gluon).
- Login de usuário no servidor (em vez de token) e criptografia dos dados.
- Eventos recorrentes e integração com Google Agenda/Outlook.
