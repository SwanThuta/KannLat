import { createRoot } from "react-dom/client";
import { usingEmulators } from "./firebase";
import "./style.css";

function App() {
  return (
    <main>
      <header>KANNLAT</header>
      <section>
        <p className="eyebrow">Platform administration</p>
        <h1>Admin portal</h1>
        <p>Organization verification, account oversight and SOS reviews will be available here.</p>
        <p className="status">Environment · {usingEmulators ? "Local emulators" : "Firebase project"}</p>
        <p className="note">Sign-in and administrative workflows are planned for later phases.</p>
      </section>
    </main>
  );
}

createRoot(document.getElementById("root")!).render(<App />);
