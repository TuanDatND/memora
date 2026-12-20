import { Route, Routes } from "react-router-dom";
import { LandingPage } from "@/features/landing/LandingPage";
import { WorkspaceStudioPage } from "@/features/app/WorkspaceStudioPage";

export default function App() {
  return (
    <Routes>
      <Route path="/" element={<LandingPage />} />
      <Route path="/app/*" element={<WorkspaceStudioPage />} />
    </Routes>
  );
}
