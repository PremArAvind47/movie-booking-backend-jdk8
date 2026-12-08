import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { createBooking, getMovies, type ApiError, type Booking, type Movie } from "../api";
import { useAuth } from "../auth";

export default function Movies() {
  const { session } = useAuth();
  const [movies, setMovies] = useState<Movie[] | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);

  async function load() {
    try {
      setMovies(await getMovies());
      setLoadError(null);
    } catch (err) {
      setLoadError((err as ApiError).message);
    }
  }
  useEffect(() => {
    load();
  }, []);

  if (loadError) return <p className="error">{loadError}</p>;
  if (!movies) return <p>Loading movies...</p>;

  return (
    <>
      <h2>Now showing</h2>
      {!session && (
        <p className="hint">
          <Link to="/login">Log in</Link> to book seats.
        </p>
      )}
      <div className="grid">
        {movies.map((m) => (
          <MovieCard key={m.id} movie={m} canBook={!!session} onBooked={load} />
        ))}
      </div>
    </>
  );
}

function MovieCard({ movie, canBook, onBooked }: { movie: Movie; canBook: boolean; onBooked: () => void }) {
  const [seats, setSeats] = useState(1);
  const [busy, setBusy] = useState(false);
  const [booking, setBooking] = useState<Booking | null>(null);
  const [error, setError] = useState<string | null>(null);

  async function book() {
    setBusy(true);
    setError(null);
    setBooking(null);
    try {
      setBooking(await createBooking(movie.id, seats));
    } catch (err) {
      const e = err as ApiError;
      setError(`${e.message} (${e.code})`);
    } finally {
      setBusy(false);
      onBooked(); // refresh the free seats
    }
  }

  return (
    <div className="card">
      <h3>{movie.title}</h3>
      <p>
        {movie.price} rupees per seat
        <br />
        {movie.freeSeats} free seats
      </p>
      {canBook && (
        <div className="row">
          <input
            type="number"
            min={1}
            max={6}
            value={seats}
            onChange={(e) => setSeats(Number(e.target.value))}
            aria-label={`Seats for ${movie.title}`}
          />
          <button onClick={book} disabled={busy}>{busy ? "Booking..." : "Book"}</button>
        </div>
      )}
      {booking && (
        <p className={booking.status === "CONFIRMED" ? "ok" : "error"}>
          {booking.status}: {booking.seats} seat(s), {booking.amount} rupees. Booking id: <code>{booking.id}</code>
        </p>
      )}
      {error && <p className="error" role="alert">{error}</p>}
    </div>
  );
}
