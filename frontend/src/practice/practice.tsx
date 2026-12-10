// PRACTICE FILE for lesson F1/F2. Not used by the real app.
// Open it in the browser: http://localhost:5173/practice.html  (after `npm run dev`)
import { useState } from "react";
import { createRoot } from "react-dom/client";

function Movie() {
  // free = the number React remembers. setFree = the ONLY way to change it.
  const [free, setFree] = useState(41);

  return (
    <div>
      <p>{free} free seats</p>
      {/* click: change the number only. React updates the <p> by itself. */}
      <button onClick={() => setFree(free - 1)}>Book 1 seat</button>
    </div>
  );
}

createRoot(document.getElementById("root")!).render(<Movie />);
