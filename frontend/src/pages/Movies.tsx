import { Link } from "react-router-dom";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { type Movie } from "../api";
import { useAuth } from "../auth";
import { useCreateBooking, useMovies } from "../hooks";

export default function Movies() {
  const { session } = useAuth();
  const { data: movies, error, isPending, refetch } = useMovies();

  if (isPending) return <p aria-live="polite">Loading movies...</p>;
  if (error)
    return (
      <div>
        <p className="error" role="alert">{error.message}</p>
        <button onClick={() => refetch()}>Try again</button>
      </div>
    );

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
          <MovieCard key={m.id} movie={m} canBook={!!session} />
        ))}
      </div>
    </>
  );
}

const seatSchema = z.object({
  seats: z.number({ error: "Enter a number" }).int("Whole seats only").min(1, "At least 1 seat").max(6, "At most 6 seats"),
});
type SeatFields = z.infer<typeof seatSchema>;

export function MovieCard({ movie, canBook }: { movie: Movie; canBook: boolean }) {
  const booking = useCreateBooking();
  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm<SeatFields>({ resolver: zodResolver(seatSchema), defaultValues: { seats: 1 } });

  const onSubmit = ({ seats }: SeatFields) => booking.mutate({ movieId: movie.id, seats });
  const result = booking.data;

  return (
    <div className="card">
      <h3>{movie.title}</h3>
      <p>
        {movie.price} rupees per seat
        <br />
        {movie.freeSeats} free seats
      </p>
      {canBook && (
        <form onSubmit={handleSubmit(onSubmit)} className="row" noValidate>
          <input
            type="number"
            aria-label={`Seats for ${movie.title}`}
            aria-invalid={!!errors.seats}
            {...register("seats", { valueAsNumber: true })}
          />
          <button disabled={booking.isPending}>{booking.isPending ? "Booking..." : "Book"}</button>
        </form>
      )}
      {errors.seats && <p className="error" role="alert">{errors.seats.message}</p>}
      <div aria-live="polite">
        {result && (
          <p className={result.status === "CONFIRMED" ? "ok" : "error"}>
            {result.status}: {result.seats} seat(s), {result.amount} rupees. Booking id: <code>{result.id}</code>
          </p>
        )}
        {booking.error && (
          <p className="error" role="alert">
            {booking.error.message} ({booking.error.code})
          </p>
        )}
      </div>
    </div>
  );
}
