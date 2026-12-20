import { Link, Route, Routes } from "react-router-dom";
import { MemoraLogo } from "@/components/brand/MemoraLogo";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";

function LandingPlaceholder() {
  return (
    <main className="min-h-screen flex flex-col items-center justify-center gap-5 p-6 text-center">
      <MemoraLogo />
      <Badge variant="soft" className="font-mono uppercase tracking-wider">
        Step 2 Complete · Ready for Landing Page
      </Badge>
      <h1 className="font-serif text-4xl tracking-tight">
        Memora Frontend Scaffold
      </h1>
      <p className="max-w-md text-sm text-muted-foreground">
        Vite + React + TypeScript + Tailwind CSS v4 + shadcn/ui are configured
        and wired to the API Gateway proxy.
      </p>
      <div className="flex items-center gap-3">
        <Button asChild size="pill-lg">
          <Link to="/app">Open Workspace</Link>
        </Button>
      </div>
    </main>
  );
}

function AppPlaceholder() {
  return (
    <main className="min-h-screen flex flex-col items-center justify-center gap-4 p-6 text-center">
      <MemoraLogo />
      <p className="text-sm text-muted-foreground">
        Workspace, Documents & RAG Chat UI will be built in Step 4.
      </p>
      <Button asChild variant="outline" size="pill">
        <Link to="/">Back to Landing</Link>
      </Button>
    </main>
  );
}

export default function App() {
  return (
    <Routes>
      <Route path="/" element={<LandingPlaceholder />} />
      <Route path="/app/*" element={<AppPlaceholder />} />
    </Routes>
  );
}
