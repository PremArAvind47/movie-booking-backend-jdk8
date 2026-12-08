import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { type Booking } from "../api";
import { useAuth } from "../auth";
import { useAllBookings, useBookingLookup } from "../hooks";

function BookingTable({ rows }: { rows: Booking[] }) {
  return (
    <div className="scroll">
      <table>
        <thead>
          <tr><th>Id</th><th>Customer</th><th>Movie</th><th>Seats</th><th>Amount</th><th>Status</th></tr>
        </thead>
        <tbody>
          {rows.map((b) => (
            <tr key={b.id}>
              <td><code>{b.id}</code></td>
              <td>{b.customerId}</td>
              <td>{b.movieTitle}</td>
              <td>{b.seats}</td>
              <td>{b.amount}</td>
              <td>{b.status}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

const schema = z.object({ id: z.string().trim().min(1, "Enter a booking id") });

export default function Bookings() {
  const { isAdmin } = useAuth();
  const [searchId, setSearchId] = useState(""); // the id we really asked for (set on submit)
  const lookup = useBookingLookup(searchId);
  const all = useAllBookings();
  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm<z.infer<typeof schema>>({ resolver: zodResolver(schema) });

  return (
    <>
      <h2>Find my booking</h2>
      <form onSubmit={handleSubmit(({ id }) => setSearchId(id))} className="row" noValidate>
        <input placeholder="Booking id" aria-label="Booking id" {...register("id")} />
        <button>Find</button>
      </form>
      {errors.id && <p className="error" role="alert">{errors.id.message}</p>}
      {lookup.isFetching && <p aria-live="polite">Searching...</p>}
      {lookup.data && <BookingTable rows={[lookup.data]} />}
      {lookup.error && (
        <p className="error" role="alert">
          {lookup.error.message} ({lookup.error.code})
        </p>
      )}

      <h2>All bookings</h2>
      {/* Hiding the button is only comfort. The server still answers 403 to a USER. */}
      {isAdmin ? (
        <button onClick={() => all.refetch()} disabled={all.isFetching}>
          {all.isFetching ? "Loading..." : "Load all bookings"}
        </button>
      ) : (
        <p className="hint">Only an ADMIN can see this list.</p>
      )}
      {all.error && (
        <p className="error" role="alert">
          {all.error.message} ({all.error.code})
        </p>
      )}
      {all.data && <BookingTable rows={all.data} />}
    </>
  );
}
