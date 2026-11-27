CREATE SCHEMA IF NOT EXISTS jarvis_llm;

CREATE TABLE IF NOT EXISTS jarvis_llm.conversations (id UUID PRIMARY KEY DEFAULT gen_random_uuid(), user_id TEXT NOT NULL, title TEXT NOT NULL DEFAULT '', created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(), updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW());
CREATE INDEX IF NOT EXISTS jarvis_llm_conversations_user_updated_idx ON jarvis_llm.conversations(user_id, updated_at DESC);

CREATE TABLE IF NOT EXISTS jarvis_llm.messages (id BIGSERIAL PRIMARY KEY, conversation_id UUID NOT NULL REFERENCES jarvis_llm.conversations(id) ON DELETE CASCADE, user_id TEXT NOT NULL, role TEXT NOT NULL CHECK (role IN ('user','assistant')), content TEXT NOT NULL, provider TEXT, created_at TIMESTAMPTZ NOT NULL DEFAULT NOW());
CREATE INDEX IF NOT EXISTS jarvis_llm_messages_conversation_idx ON jarvis_llm.messages(conversation_id, id);

CREATE TABLE IF NOT EXISTS jarvis_llm.memories (id BIGSERIAL PRIMARY KEY, user_id TEXT NOT NULL, note TEXT NOT NULL, created_at TIMESTAMPTZ NOT NULL DEFAULT NOW());
CREATE INDEX IF NOT EXISTS jarvis_llm_memories_user_created_idx ON jarvis_llm.memories(user_id, created_at DESC);
