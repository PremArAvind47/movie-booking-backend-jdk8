import { useState } from "react";
import { useNavigate } from "react-router-dom";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { login, type ApiError } from "../api";
import { useAuth } from "../auth";

// The rules of the form live in ONE place (a schema). The same schema gives the TypeScript type.
const schema = z.object({
  username: z.string().trim().min(1, "Enter your username"),
  password: z.string().min(1, "Enter your password"),
});
type Fields = z.infer<typeof schema>;

export default function Login() {
  const { signIn } = useAuth();
  const navigate = useNavigate();
  const [serverError, setServerError] = useState<string | null>(null);
  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<Fields>({ resolver: zodResolver(schema), defaultValues: { username: "user", password: "user123" } });

  // handleSubmit runs the rules first; onSubmit is called only when the form is valid.
  async function onSubmit(values: Fields) {
    setServerError(null);
    try {
      signIn(await login(values.username, values.password));
      navigate("/");
    } catch (err) {
      setServerError((err as ApiError).message);
    }
  }

  return (
    <form onSubmit={handleSubmit(onSubmit)} className="card narrow" noValidate>
      <h2>Log in</h2>
      <label>
        Username
        <input {...register("username")} autoComplete="username" aria-invalid={!!errors.username} />
        {errors.username && <span className="error" role="alert">{errors.username.message}</span>}
      </label>
      <label>
        Password
        <input type="password" {...register("password")} autoComplete="current-password" aria-invalid={!!errors.password} />
        {errors.password && <span className="error" role="alert">{errors.password.message}</span>}
      </label>
      <button disabled={isSubmitting}>{isSubmitting ? "Please wait..." : "Log in"}</button>
      {serverError && <p className="error" role="alert">{serverError}</p>}
      <p className="hint">Demo users: user/user123, ravi/ravi123, admin/admin123</p>
    </form>
  );
}
