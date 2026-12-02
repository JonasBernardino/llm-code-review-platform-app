# LLM Code Review Platform

Backend da plataforma experimental usada para executar tarefas de revisão automatizada de código com modelos de linguagem. A aplicação oferece configurações para os provedores de modelos, persistência das execuções e consulta a informações de contexto de repositório.

## Requisitos

- Java compatível com a versão declarada no `pom.xml`.
- Docker e Docker Compose, para executar o PostgreSQL localmente.
- Credenciais configuradas por variáveis de ambiente para cada provedor que será utilizado.
- Arquivos Markdown de contexto de repositório disponíveis localmente quando forem executadas condições que dependem desses documentos.

## Configuração

Defina as variáveis no ambiente antes de iniciar a aplicação. Não grave credenciais neste repositório.

```text
DB_PASSWORD=<senha do PostgreSQL>
DB_URL=jdbc:postgresql://localhost:5432/llm_code_review
DB_USERNAME=postgres
OPENAI_API_KEY=<chave OpenAI, se utilizada>
DASHSCOPE_API_KEY=<chave DashScope, se utilizada>
DEEPSEEK_API_KEY=<chave DeepSeek, se utilizada>
REPO_CONTEXTS_DIR=<diretório local dos documentos Markdown de contexto>
```

As variáveis de chave só são necessárias para os provedores correspondentes. A aplicação configura também Ollama; nesse caso, ajuste `OLLAMA_BASE_URL` se o serviço não estiver em `http://127.0.0.1:11434`.

## Banco de dados local

O Compose publica o PostgreSQL na porta `5432` e exige `DB_PASSWORD`:

```powershell
$env:DB_PASSWORD = "sua-senha-local"
docker compose -f docker/docker-compose.yml up -d
```

O banco criado pelo Compose chama-se `llm_code_review`. A aplicação executa as migrações Flyway ao iniciar. Se usar uma instância PostgreSQL diferente, configure `DB_URL`, `DB_USERNAME` e `DB_PASSWORD` de acordo com ela.

## Execução

No Windows, com as variáveis de ambiente configuradas:

```powershell
.\mvnw.cmd spring-boot:run
```

Para empacotar a aplicação:

```powershell
.\mvnw.cmd clean package
```

## Contextos de repositório

Os documentos Markdown não são incluídos neste repositório. Configure `REPO_CONTEXTS_DIR` para apontar ao diretório local que contém os contextos necessários. A disponibilidade e a autorização de redistribuição dos conjuntos de dados devem ser verificadas separadamente antes de publicá-los.

## Segurança

- Mantenha chaves de API e senhas apenas em variáveis de ambiente ou em arquivos locais ignorados pelo Git.
- Não publique arquivos `.env`, dumps de banco, credenciais ou dados que não tenham autorização de redistribuição.
- Se uma credencial for exposta, revogue-a no provedor e gere outra; remover o valor do arquivo não limpa commits anteriores.

## Licença

Defina aqui a licença de distribuição do código e dos artefatos antes da publicação pública.
