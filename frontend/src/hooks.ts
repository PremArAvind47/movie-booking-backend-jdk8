// Custom hooks = our own functions that use React hooks. Pages stay small and only show things.
import { useCallback, useEffect, useReducer, useRef } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { createBooking, getBooking, getMovies, listBookings, streamAi, type ApiError, type Booking, type Movie } from "./api";

// React Query keeps the server data (loading, error, cache). We do not write useEffect + fetch by hand.
export const useMovies = () => useQuery<Movie[], ApiError>({ queryKey: ["movies"], queryFn: getMovies });

export function useCreateBooking() {
  const client = useQueryClient();
  return useMutation<Booking, ApiError, { movieId: number; seats: number }>({
    mutationFn: ({ movieId, seats }) => createBooking(movieId, seats),
    // after a booking the free seats changed: ask the server again
    onSettled: () => client.invalidateQueries({ queryKey: ["movies"] }),
  });
}

export const useBookingLookup = (id: string) =>
  useQuery<Booking, ApiError>({ queryKey: ["booking", id], queryFn: () => getBooking(id), enabled: id !== "" });

// enabled:false = do not load by itself; the page calls refetch() when the admin clicks.
export const useAllBookings = () =>
  useQuery<Booking[], ApiError>({ queryKey: ["bookings"], queryFn: listBookings, enabled: false });

// ---- streaming answer: a small state machine with useReducer ----
export type StreamState = { status: "idle" | "streaming" | "done" | "error"; text: string; error: string | null };
export type StreamAction =
  | { type: "start" }
  | { type: "piece"; piece: string }
  | { type: "done" }
  | { type: "fail"; message: string };

export const initialStream: StreamState = { status: "idle", text: "", error: null };

export function streamReducer(state: StreamState, action: StreamAction): StreamState {
  switch (action.type) {
    case "start":
      return { status: "streaming", text: "", error: null };
    case "piece":
      return { ...state, text: state.text + action.piece };
    case "done":
      return { ...state, status: "done" };
    case "fail":
      return { ...state, status: "error", error: action.message };
  }
}

export function useStreamingAnswer() {
  const [state, dispatch] = useReducer(streamReducer, initialStream);
  const abort = useRef<AbortController | null>(null);

  const stop = useCallback(() => abort.current?.abort(), []);
  useEffect(() => stop, [stop]); // leaving the page stops the stream

  const ask = useCallback(async (question: string) => {
    abort.current?.abort();
    const controller = new AbortController();
    abort.current = controller;
    dispatch({ type: "start" });
    try {
      await streamAi(question, (piece) => dispatch({ type: "piece", piece }), controller.signal);
      // "done" also after Stop (we keep the part that already arrived).
      // If a newer question has started, this old one must not touch the state.
      if (abort.current === controller) dispatch({ type: "done" });
    } catch (e) {
      if (abort.current !== controller) return;
      const x = e as ApiError;
      dispatch({ type: "fail", message: `${x.message} (${x.code})` });
    }
  }, []);

  return { ...state, ask, stop };
}
