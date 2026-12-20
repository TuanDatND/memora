import { useCallback, useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import { AlertCircle, ArrowLeft, Plus } from "lucide-react";
import { MemoraLogo } from "@/components/brand/MemoraLogo";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import type { Workspace } from "@/types/workspace";
import type { DocumentItem } from "@/types/document";
import type { ChatMessage, Citation, Conversation } from "@/types/chat";
import {
  createWorkspace,
  listWorkspaces,
} from "@/features/workspaces/api";
import {
  deleteDocument,
  listDocuments,
} from "@/features/documents/api";
import {
  askQuestion,
  createConversation,
  listConversations,
  listMessages,
} from "@/features/chat/api";
import { WorkspaceSidebar } from "@/features/workspaces/components/WorkspaceSidebar";
import { CreateWorkspaceModal } from "@/features/workspaces/components/CreateWorkspaceModal";
import { ChatPanel } from "@/features/chat/components/ChatPanel";
import { CitationDrawer } from "@/features/chat/components/CitationDrawer";

const TRANSIENT_DOC_STATUSES = new Set([
  "UPLOADING",
  "PENDING",
  "INDEXING",
  "DELETING",
]);

export function WorkspaceStudioPage() {
  const [workspaces, setWorkspaces] = useState<Workspace[]>([]);
  const [activeWorkspaceId, setActiveWorkspaceId] = useState<string | null>(
    null
  );
  const [createWsOpen, setCreateWsOpen] = useState(false);

  const [documents, setDocuments] = useState<DocumentItem[]>([]);
  const [loadingDocs, setLoadingDocs] = useState(false);

  const [conversations, setConversations] = useState<Conversation[]>([]);
  const [activeConversationId, setActiveConversationId] = useState<
    string | null
  >(null);
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [loadingMessages, setLoadingMessages] = useState(false);
  const [sending, setSending] = useState(false);

  const [inspectedCitations, setInspectedCitations] = useState<Citation[]>([]);
  const [activeCitationIdx, setActiveCitationIdx] = useState<number | null>(
    null
  );

  const [bannerError, setBannerError] = useState<string | null>(null);

  const activeWorkspace = useMemo(
    () => workspaces.find((w) => w.id === activeWorkspaceId) ?? null,
    [workspaces, activeWorkspaceId]
  );

  const readyDocCount = useMemo(
    () => documents.filter((d) => d.status === "READY").length,
    [documents]
  );

  const loadWorkspaces = useCallback(async () => {
    try {
      setBannerError(null);
      const list = await listWorkspaces();
      setWorkspaces(list);
      setActiveWorkspaceId((prev) => {
        if (prev && list.some((w) => w.id === prev)) return prev;
        return list[0]?.id ?? null;
      });
    } catch (err) {
      setBannerError(
        err instanceof Error
          ? `${err.message} — Make sure API Gateway is running on http://localhost:8080.`
          : "Cannot connect to Memora API Gateway."
      );
    }
  }, []);

  const loadDocuments = useCallback(async (wsId: string, silent = false) => {
    if (!silent) setLoadingDocs(true);
    try {
      const docs = await listDocuments(wsId);
      setDocuments(docs);
    } catch (err) {
      if (!silent) {
        setBannerError(
          err instanceof Error ? err.message : "Failed to load documents."
        );
      }
    } finally {
      if (!silent) setLoadingDocs(false);
    }
  }, []);

  const loadConversations = useCallback(async (wsId: string) => {
    try {
      const convs = await listConversations(wsId);
      setConversations(convs);
      setActiveConversationId(convs[0]?.id ?? null);
    } catch {
      setConversations([]);
      setActiveConversationId(null);
    }
  }, []);

  // Initial workspace load
  useEffect(() => {
    void loadWorkspaces();
  }, [loadWorkspaces]);

  // Load docs & conversations whenever active workspace changes
  useEffect(() => {
    if (!activeWorkspaceId) {
      setDocuments([]);
      setConversations([]);
      setActiveConversationId(null);
      setMessages([]);
      setInspectedCitations([]);
      setActiveCitationIdx(null);
      return;
    }
    void loadDocuments(activeWorkspaceId);
    void loadConversations(activeWorkspaceId);
  }, [activeWorkspaceId, loadDocuments, loadConversations]);

  // Load messages whenever active conversation changes
  useEffect(() => {
    if (!activeConversationId) {
      setMessages([]);
      setInspectedCitations([]);
      setActiveCitationIdx(null);
      return;
    }
    let cancelled = false;
    setLoadingMessages(true);
    listMessages(activeConversationId)
      .then((msgs) => {
        if (cancelled) return;
        setMessages(msgs);
        const latestWithCits = [...msgs]
          .reverse()
          .find((m) => m.role === "ASSISTANT" && m.citations?.length > 0);
        if (latestWithCits) {
          setInspectedCitations(latestWithCits.citations);
          setActiveCitationIdx(latestWithCits.citations[0]?.index ?? null);
        } else {
          setInspectedCitations([]);
          setActiveCitationIdx(null);
        }
      })
      .catch(() => {
        if (!cancelled) setMessages([]);
      })
      .finally(() => {
        if (!cancelled) setLoadingMessages(false);
      });

    return () => {
      cancelled = true;
    };
  }, [activeConversationId]);

  // Auto-poll documents every 3s while any document is indexing/deleting
  useEffect(() => {
    if (!activeWorkspaceId) return;
    const hasTransient = documents.some((d) =>
      TRANSIENT_DOC_STATUSES.has(d.status)
    );
    if (!hasTransient) return;

    const timer = window.setInterval(() => {
      void loadDocuments(activeWorkspaceId, true);
    }, 3000);

    return () => window.clearInterval(timer);
  }, [activeWorkspaceId, documents, loadDocuments]);

  const handleCreateWorkspace = async (name: string) => {
    const created = await createWorkspace({ name });
    setWorkspaces((prev) => [created, ...prev]);
    setActiveWorkspaceId(created.id);
  };

  const handleDocumentUploaded = (doc: DocumentItem) => {
    setDocuments((prev) => [doc, ...prev.filter((d) => d.id !== doc.id)]);
  };

  const handleDeleteDocument = async (doc: DocumentItem) => {
    if (!activeWorkspaceId) return;
    try {
      await deleteDocument(activeWorkspaceId, doc.id);
      setDocuments((prev) =>
        prev.map((d) => (d.id === doc.id ? { ...d, status: "DELETING" } : d))
      );
    } catch (err) {
      setBannerError(
        err instanceof Error ? err.message : "Failed to delete document."
      );
    }
  };

  const handleNewConversation = async () => {
    if (!activeWorkspaceId) return;
    try {
      const title = `Session ${conversations.length + 1}`;
      const conv = await createConversation(activeWorkspaceId, { title });
      setConversations((prev) => [conv, ...prev]);
      setActiveConversationId(conv.id);
      setMessages([]);
      setInspectedCitations([]);
      setActiveCitationIdx(null);
    } catch (err) {
      setBannerError(
        err instanceof Error ? err.message : "Failed to create conversation."
      );
    }
  };

  const handleSendQuestion = async (question: string) => {
    if (!activeWorkspaceId) return;
    setSending(true);
    setBannerError(null);

    try {
      let convId = activeConversationId;
      if (!convId) {
        const title = question.slice(0, 48);
        const created = await createConversation(activeWorkspaceId, { title });
        setConversations((prev) => [created, ...prev]);
        setActiveConversationId(created.id);
        convId = created.id;
      }

      const optimisticUser: ChatMessage = {
        id: `temp-user-${Date.now()}`,
        role: "USER",
        content: question,
        citations: [],
        modelUsed: null,
        latencyMs: null,
        createdAt: new Date().toISOString(),
      };
      setMessages((prev) => [...prev, optimisticUser]);

      const idempotencyKey = crypto.randomUUID();
      const res = await askQuestion(convId, { question }, idempotencyKey);

      const assistantMsg: ChatMessage = {
        id: res.messageId,
        role: "ASSISTANT",
        content: res.answer,
        citations: res.citations ?? [],
        modelUsed: res.modelUsed,
        cacheHit: res.cacheHit,
        latencyMs: res.latencyMs,
        createdAt: new Date().toISOString(),
      };

      setMessages((prev) => [...prev, assistantMsg]);
      if (assistantMsg.citations.length > 0) {
        setInspectedCitations(assistantMsg.citations);
        setActiveCitationIdx(assistantMsg.citations[0].index);
      }
    } catch (err) {
      setBannerError(
        err instanceof Error ? err.message : "Failed to get answer from Memora."
      );
    } finally {
      setSending(false);
    }
  };

  const handleSelectCitation = (citations: Citation[], index: number) => {
    setInspectedCitations(citations);
    setActiveCitationIdx(index);
  };

  return (
    <div className="flex h-screen flex-col bg-background text-foreground overflow-hidden">
      {/* Top Studio Header */}
      <header className="flex h-14 shrink-0 items-center justify-between border-b border-border bg-background/90 px-4 md:px-5">
        <div className="flex items-center gap-3.5">
          <Link to="/" aria-label="Back to Memora Landing">
            <MemoraLogo />
          </Link>
          <span className="hidden sm:inline-block h-4 w-px bg-border" />
          <Badge variant="outline" className="hidden sm:inline-flex font-mono text-[11px]">
            {activeWorkspace ? activeWorkspace.name : "Notebook Studio"}
          </Badge>
        </div>

        <div className="flex items-center gap-2">
          <Button
            type="button"
            variant="outline"
            size="pill"
            className="gap-1.5"
            onClick={() => setCreateWsOpen(true)}
          >
            <Plus className="size-3.5" />
            New Workspace
          </Button>
          <Button asChild variant="ghost" size="pill" className="gap-1">
            <Link to="/">
              <ArrowLeft className="size-3.5" />
              Landing
            </Link>
          </Button>
        </div>
      </header>

      {/* Optional error banner */}
      {bannerError && (
        <div className="flex items-center justify-between gap-3 border-b border-destructive/25 bg-destructive/10 px-4 py-2 text-xs text-destructive">
          <div className="flex items-center gap-2 min-w-0">
            <AlertCircle className="size-4 shrink-0" />
            <span className="truncate">{bannerError}</span>
          </div>
          <Button
            type="button"
            variant="ghost"
            size="sm"
            className="h-6 px-2 text-xs text-destructive hover:bg-destructive/15"
            onClick={() => void loadWorkspaces()}
          >
            Retry
          </Button>
        </div>
      )}

      {/* 3-Column NotebookLM-inspired Studio Grid */}
      <main className="flex-1 min-h-0 grid grid-cols-1 lg:grid-cols-[290px_minmax(0,1fr)_320px] gap-3.5 p-3.5 overflow-hidden">
        <WorkspaceSidebar
          workspaces={workspaces}
          activeWorkspaceId={activeWorkspaceId}
          onSelectWorkspace={setActiveWorkspaceId}
          onOpenCreateWorkspace={() => setCreateWsOpen(true)}
          documents={documents}
          loadingDocs={loadingDocs}
          onDocumentUploaded={handleDocumentUploaded}
          onDeleteDocument={handleDeleteDocument}
          onRefreshDocuments={() =>
            activeWorkspaceId && void loadDocuments(activeWorkspaceId)
          }
        />

        <ChatPanel
          workspaceName={activeWorkspace?.name ?? null}
          readyDocCount={readyDocCount}
          conversations={conversations}
          activeConversationId={activeConversationId}
          onSelectConversation={setActiveConversationId}
          onNewConversation={() => void handleNewConversation()}
          messages={messages}
          loadingMessages={loadingMessages}
          sending={sending}
          onSendQuestion={handleSendQuestion}
          onSelectCitation={handleSelectCitation}
        />

        <div className="hidden lg:block h-full min-h-0">
          <CitationDrawer
            citations={inspectedCitations}
            activeIndex={activeCitationIdx}
            onSelectIndex={setActiveCitationIdx}
          />
        </div>
      </main>

      <CreateWorkspaceModal
        open={createWsOpen}
        onOpenChange={setCreateWsOpen}
        onSubmit={handleCreateWorkspace}
      />
    </div>
  );
}
