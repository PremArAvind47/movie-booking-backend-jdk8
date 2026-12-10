// PRACTICE FILE for lesson F1/F2. Not used by the real app.
// Open it in the browser: http://localhost:5173/practice.html  (after `npm run dev`)
// Part 2 needs the backend running (start-all.bat), because it calls /api/v1/movies.
import { useEffect, useState } from "react";
import { createRoot } from "react-dom/client";

// ---- Part 1: a number that changes on click ----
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

// ---- Part 2: the SAME as the plain JS fetch example ----
// The shape of one movie from the backend.
type MovieFromBackend = { id: number; title: string; price: number; freeSeats: number };

function FirstMovieSeats() {
  // movies = the list we remember. At the start it is empty.
  const [movies, setMovies] = useState<MovieFromBackend[]>([]);

  // useEffect with [] = "run this once, when the page first appears".
  useEffect(() => {
    fetch("/api/v1/movies")
      .then((response) => response.json())
      .then((data) => setMovies(data)); // save the data. React then redraws by itself.
  }, []);

  // No data yet: show "loading...".
  if (movies.length === 0) {
    return <p>loading...</p>;
  }

  // Data is here: show it. No getElementById, no innerText.
  return (
    <p>
      {movies[0].title}: {movies[0].freeSeats} free seats
    </p>
  );
}

createRoot(document.getElementById("root")!).render(
  <div>
    <Movie />
    <FirstMovieSeats />
  </div>,
);
