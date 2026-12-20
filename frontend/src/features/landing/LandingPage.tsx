import "./landing.css";
import { Navbar } from "./components/Navbar";
import { HeroHeader } from "./components/HeroHeader";
import { ScannerBelt } from "./components/ScannerBelt";

export function LandingPage() {
  return (
    <main className="memora-stage">
      <Navbar />
      <HeroHeader />
      <ScannerBelt />
    </main>
  );
}
