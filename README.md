# Artefatos da dissertação — ContextCRBench

Este repositório reúne a API, a interface web e os resultados por item das execuções oficiais da pesquisa sobre estratégias de disponibilização de contexto de repositório em tarefas de revisão automatizada de código.

## Conteúdo

- `llm-code-review-platform/`: API Spring Boot, migrações do banco PostgreSQL e prompts das Tarefas 1, 2 e 3.
- `llm-code-review-platform-web/`: interface web Angular.
- `resultados_itens_oficiais_144_execucoes.csv`: saídas por item das 144 execuções oficiais, totalizando 51.840 registros. O CSV inclui tarefa, condição, modelo, nível de contexto, identificadores da execução e do item, rótulo de referência, resposta, validade estrutural e latência. Está codificado em UTF-8 com BOM para facilitar a abertura em planilhas.

A lista oficial de execuções está em `artefatos/run_ids.json`. Ela contém os 144 IDs indicados pelo usuário a partir de `mestrado.pdf` e foi usada para filtrar os resultados consultados no banco em uma transação somente leitura. O PDF não está incluído neste repositório.

## Requisitos

- Java na versão compatível declarada no `pom.xml` da API.
- Docker e Docker Compose para o PostgreSQL local.
- Node.js e npm nas versões compatíveis com o `package.json` do front-end.
- Chaves de API dos provedores que forem utilizados.
- Arquivos de contexto Markdown do repositório e os dados do benchmark, obtidos separadamente.

## Configuração e execução da API

Configure as variáveis necessárias no ambiente. Não coloque chaves ou senhas neste repositório.

```text
DB_PASSWORD=<senha local do PostgreSQL>
DB_URL=jdbc:postgresql://localhost:5432/llm_code_review
DB_USERNAME=postgres
OPENAI_API_KEY=<chave, se utilizar OpenAI>
DASHSCOPE_API_KEY=<chave, se utilizar DashScope>
DEEPSEEK_API_KEY=<chave, se utilizar DeepSeek>
REPO_CONTEXTS_DIR=<caminho local dos documentos Markdown de contexto>
```

Na raiz do repositório:

```powershell
$env:DB_PASSWORD = "sua-senha-local"
docker compose -f llm-code-review-platform/docker/docker-compose.yml up -d
cd llm-code-review-platform
.\mvnw.cmd spring-boot:run
```

As migrações do banco são gerenciadas pelo Flyway. O diretório de contextos não está incluído; configure `REPO_CONTEXTS_DIR` para apontar aos documentos disponíveis localmente.

## Configuração e execução do front-end

Em outro terminal, na raiz do repositório:

```powershell
cd llm-code-review-platform-web
npm ci
npm start
```

A interface usa a URL de API configurada no código-fonte. Para outro ambiente, ajuste essa configuração antes de iniciar a aplicação.

## Resultados e reprodução

O CSV disponibiliza os registros de resultado das execuções oficiais para inspeção e análises próprias. Ele contém respostas dos modelos e rótulos de referência; confirme as condições de redistribuição do benchmark antes de espelhá-lo ou republicá-lo.

Este repositório não inclui o corpus completo, os documentos Markdown de contexto nem um script autônomo que refaça toda a análise estatística da dissertação. Assim, o CSV permite examinar as saídas exportadas, mas a repetição integral do experimento exige obter esses dados e configurar as credenciais e os serviços necessários. Não execute novas chamadas aos modelos esperando reproduzir exatamente respostas já coletadas: provedores e versões de modelos podem mudar.

## Segurança e redistribuição

- Nunca publique `.env`, senhas, chaves de API ou dumps de banco com credenciais.
- Revogue e substitua qualquer credencial que tenha sido exposta anteriormente.
- Verifique a licença do código, do benchmark e dos dados antes de redistribuí-los.

## Licença

A licença de distribuição ainda precisa ser definida pelos mantenedores antes da publicação pública.

