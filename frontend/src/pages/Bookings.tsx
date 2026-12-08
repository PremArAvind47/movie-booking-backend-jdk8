import { useState, type FormEvent } from "react";
import { getBooking, listBookings, type ApiError, type Booking } from "../api";
import { useAuth } from "../auth";

function BookingRow({ b }: { b: Booking }) {
  return (
    <tr>
      <td><code>{b.id}</code></td>
      <td>{b.customerId}</td>
      <td>{b.movieTitle}</td>
      <td>{b.seats}</td>
      <td>{b.amount}</td>
      <td>{b.status}</td>
    </tr>
  );
}

export default function Bookings() {
  const { isAdmin } = useAuth();
  const [id, setId] = useState("");
  const [found, setFound] = useState<Booking | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [all, setAll] = useState<Booking[] | null>(null);
  const [allError, setAllError] = useState<string | null>(null);

  async function find(e: FormEvent) {
    e.preventDefault();
    setError(null);
    setFound(null);
    try {
      setFound(await getBooking(id.trim()));
    } catch (err) {
      const x = err as ApiError;
      setError(`${x.message} (${x.code})`);
    }
  }

  async function loadAll() {
    setAllError(null);
    try {
      setAll(await listBookings());
    } catch (err) {
      const x = err as ApiError;
      setAllError(`${x.message} (${x.code})`);
    }
  }

  return (
    <>
      <h2>Find my booking</h2>
      <form onSubmit={find} className="row">
        <input placeholder="Booking id" value={id} onChange={(e) => setId(e.target.value)} />
        <button disabled={!id.trim()}>Find</button>
      </form>
      {found && (
        <table>
          <thead><tr><th>Id</th><th>Customer</th><th>Movie</th><th>Seats</th><th>Amount</th><th>Status</th></tr></thead>
          <tbody><BookingRow b={found} /></tbody>
        </table>
      )}
      {error && <p className="error" role="alert">{error}</p>}

      <h2>All bookings</h2>
      {/* Hiding the button is only comfort. The server still answers 403 to a USER. */}
      {isAdmin ? <button onClick={loadAll}>Load all bookings</button> : <p className="hint">Only an ADMIN can see this list.</p>}
      {allError && <p className="error" role="alert">{allError}</p>}
      {all && (
        <table>
          <thead><tr><th>Id</th><th>Customer</th><th>Movie</th><th>Seats</th><th>Amount</th><th>Status</th></tr></thead>
          <tbody>{all.map((b) => <BookingRow key={b.id} b={b} />)}</tbody>
        </table>
      )}
    </>
  );
}
