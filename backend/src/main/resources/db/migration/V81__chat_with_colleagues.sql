-- MSG-29: the colleagues a team message was sent to (lower-case emails, comma separated). They get it by email with a link to the chat.
ALTER TABLE message ADD COLUMN sent_to VARCHAR(2600) NULL;
-- ASK-13: Scout's answer in the team chat: the Ask conversation that holds the actions it prepared.
ALTER TABLE message ADD COLUMN ask_conversation_id BINARY(16) NULL;
