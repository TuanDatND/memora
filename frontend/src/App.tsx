import { Link, Route, Routes } from "react-router-dom";
import { MemoraLogo } from "@/components/brand/MemoraLogo";
import { Button } from "@/components/ui/button";
import { LandingPage } from "@/features/landing/LandingPage";

function AppPlaceholder() {
  return (
    <main className="min-h-screen flex flex-col items-center justify-center gap-4 p-6 text-center">
      <MemoraLogo />
      <p className="text-sm text-muted-foreground">
        Workspace, Documents &amp; RAG Chat UI will be built in Step 4.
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
      <Route path="/" element={<LandingPage />} />
      <Route path="/app/*" element={<AppPlaceholder />} />
    </Routes>
  );
}
