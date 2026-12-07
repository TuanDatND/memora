CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE workspaces (
    id          UUID PRIMARY KEY,
    owner_id    UUID         NOT NULL,
    name        VARCHAR(120) NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_workspaces_owner_id ON workspaces (owner_id);

CREATE TABLE documents (
    id               UUID PRIMARY KEY,
    workspace_id     UUID         NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    file_name        VARCHAR(255) NOT NULL,
    content_type     VARCHAR(100) NOT NULL,
    size_bytes       BIGINT       NOT NULL CHECK (size_bytes > 0),
    storage_key      TEXT         NOT NULL UNIQUE,
    sha256_checksum  VARCHAR(64),
    status           VARCHAR(30)  NOT NULL CHECK (
        status IN ('UPLOADING', 'PENDING', 'INDEXING', 'READY', 'FAILED', 'DELETING', 'DELETED')
    ),
    chunk_count      INT          NOT NULL DEFAULT 0,
    embedding_model  VARCHAR(100),
    error_message    TEXT,
    version          BIGINT       NOT NULL DEFAULT 0,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_documents_workspace_status ON documents (workspace_id, status);

CREATE TABLE document_chunks (
    id                UUID PRIMARY KEY,
    workspace_id      UUID        NOT NULL,
    document_id       UUID        NOT NULL REFERENCES documents (id) ON DELETE CASCADE,
    document_version  BIGINT      NOT NULL,
    chunk_index       INT         NOT NULL,
    page_number       INT,
    content           TEXT        NOT NULL,
    embedding         vector(768) NOT NULL,
    content_tsv       tsvector GENERATED ALWAYS AS (to_tsvector('simple', content)) STORED,
    CONSTRAINT uq_document_chunks_doc_ver_idx UNIQUE (document_id, document_version, chunk_index)
);

CREATE INDEX idx_document_chunks_workspace_doc ON document_chunks (workspace_id, document_id);
CREATE INDEX idx_document_chunks_embedding_hnsw ON document_chunks USING hnsw (embedding vector_cosine_ops);
CREATE INDEX idx_document_chunks_content_tsv_gin ON document_chunks USING gin (content_tsv);
