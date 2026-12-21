import { useEffect, useRef, useState, type KeyboardEvent } from "react";
import { Send, Plus, MessageSquare, Loader2, Sparkles } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Textarea } from "@/components/ui/textarea";
import { cn } from "@/lib/utils";
import type { ChatMessage, Citation, Conversation } from "@/types/chat";
import { MessageBubble } from "./MessageBubble";

interface ChatPanelProps {
  workspaceName: string | null;
  readyDocCount: number;
  conversations: Conversation[];
  activeConversationId: string | null;
  onSelectConversation: (id: string) => void;
  onNewConversation: () => void;
  messages: ChatMessage[];
  loadingMessages: boolean;
  sending: boolean;
  onSendQuestion: (question: string) => Promise<void>;
  onSelectCitation: (citations: Citation[], index: number) => void;
}

const SUGGESTED_PROMPTS = [
  "Summarize the key concepts from my uploaded documents.",
  "What are the main architectural trade-offs discussed?",
  "List the important failure modes and recovery steps.",
];

export function ChatPanel({
  workspaceName,
  readyDocCount,
  conversations,
  activeConversationId,
  onSelectConversation,
  onNewConversation,
  messages,
  loadingMessages,
  sending,
  onSendQuestion,
  onSelectCitation,
}: ChatPanelProps) {
  const [input, setInput] = useState("");
  const endRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    endRef.current?.scrollIntoView({ behavior: sending ? "auto" : "smooth" });
  }, [messages, sending]);

  const handleSend = async () => {
    const trimmed = input.trim();
    if (!trimmed || sending || !workspaceName) return;
    setInput("");
    await onSendQuestion(trimmed);
  };

  const onKeyDown = (e: KeyboardEvent<HTMLTextAreaElement>) => {
    if (e.key === "Enter" && !e.shiftKey) {
      e.preventDefault();
      void handleSend();
    }
  };

  return (
    <section className="flex h-full flex-col rounded-2xl border border-border bg-card overflow-hidden">
      {/* Conversation tabs header */}
      <div className="flex items-center gap-2 border-b border-border px-3.5 py-2.5 overflow-x-auto">
        <Button
          type="button"
          variant="outline"
          size="sm"
          className="h-7 shrink-0 gap-1 rounded-full text-xs"
          onClick={onNewConversation}
          disabled={!workspaceName}
        >
          <Plus className="size-3.5" />
          New Chat
        </Button>

        <div className="flex items-center gap-1.5 min-w-0">
          {conversations.map((conv) => {
            const active = conv.id === activeConversationId;
            return (
              <button
                key={conv.id}
                type="button"
                onClick={() => onSelectConversation(conv.id)}
                className={cn(
                  "inline-flex items-center gap-1.5 rounded-full px-3 py-1 text-xs font-medium transition-colors max-w-[190px] cursor-pointer",
                  active
                    ? "bg-foreground text-white"
                    : "bg-secondary/70 text-foreground/80 hover:bg-secondary"
                )}
                title={conv.title}
              >
                <MessageSquare className="size-3 shrink-0 opacity-75" />
                <span className="truncate">{conv.title}</span>
              </button>
            );
          })}
        </div>
      </div>

      {/* Message feed */}
      <div className="flex-1 overflow-y-auto px-4 md:px-6 py-5 space-y-4">
        {!workspaceName ? (
          <div className="flex h-full flex-col items-center justify-center text-center max-w-md mx-auto">
            <h2 className="font-serif text-2xl text-foreground">
              Select or create a workspace
            </h2>
            <p className="mt-2 text-sm text-muted-foreground">
              Each workspace isolates your documents, vector embeddings, and
              Q&amp;A history.
            </p>
          </div>
        ) : loadingMessages ? (
          <div className="flex h-full items-center justify-center gap-2 text-xs text-muted-foreground">
            <Loader2 className="size-4 animate-spin" />
            Loading conversation...
          </div>
        ) : messages.length === 0 ? (
          <div className="flex h-full flex-col items-center justify-center text-center max-w-lg mx-auto">
            <div className="flex size-11 items-center justify-center rounded-2xl bg-accent text-primary mb-4">
              <Sparkles className="size-5" />
            </div>
            <h2 className="font-serif text-2xl md:text-3xl tracking-tight text-foreground">
              Ask <span className="italic">{workspaceName}</span>
            </h2>
            <p className="mt-2 text-sm text-muted-foreground">
              {readyDocCount > 0
                ? `${readyDocCount} indexed ${readyDocCount === 1 ? "source is" : "sources are"} ready. Every answer is grounded with page citations.`
                : "Upload a PDF, Markdown, or TXT file in the left panel first so Memora has sources to cite."}
            </p>

            {readyDocCount > 0 && (
              <div className="mt-5 flex flex-wrap justify-center gap-2">
                {SUGGESTED_PROMPTS.map((prompt) => (
                  <button
                    key={prompt}
                    type="button"
                    onClick={() => void onSendQuestion(prompt)}
                    disabled={sending}
                    className="rounded-xl border border-border bg-background/60 px-3 py-2 text-left text-xs text-foreground/85 hover:border-primary/60 hover:bg-white transition-colors cursor-pointer"
                  >
                    {prompt}
                  </button>
                ))}
              </div>
            )}
          </div>
        ) : (
          <>
            {messages
              .filter(
                (msg) => !(msg.role === "ASSISTANT" && msg.content.length === 0)
              )
              .map((msg) => (
                <MessageBubble
                  key={msg.id}
                  message={msg}
                  onSelectCitation={onSelectCitation}
                />
              ))}
            {sending &&
              (messages.length === 0 ||
                messages[messages.length - 1]?.role !== "ASSISTANT" ||
                messages[messages.length - 1]?.content.length === 0) && (
                <div className="flex items-center gap-2.5 rounded-2xl border border-border bg-background/60 px-4 py-3 text-xs font-mono text-muted-foreground">
                  <Loader2 className="size-3.5 animate-spin text-primary" />
                  Searching pgvector + full-text index &amp; generating cited
                  answer...
                </div>
              )}
            <div ref={endRef} />
          </>
        )}
      </div>

      {/* Composer */}
      <div className="border-t border-border bg-background/40 p-3.5">
        <div className="flex items-end gap-2">
          <Textarea
            value={input}
            onChange={(e) => setInput(e.target.value)}
            onKeyDown={onKeyDown}
            placeholder={
              workspaceName
                ? `Ask anything about ${workspaceName}... (Enter to send)`
                : "Create a workspace first..."
            }
            disabled={!workspaceName || sending}
            rows={2}
            className="min-h-[48px] max-h-36 resize-none rounded-xl bg-white"
          />
          <Button
            type="button"
            size="icon"
            className="size-11 shrink-0 rounded-xl"
            onClick={() => void handleSend()}
            disabled={!workspaceName || !input.trim() || sending}
            title="Send question"
          >
            {sending ? (
              <Loader2 className="size-4 animate-spin" />
            ) : (
              <Send className="size-4" />
            )}
          </Button>
        </div>
      </div>
    </section>
  );
}
