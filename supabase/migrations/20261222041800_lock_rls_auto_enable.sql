-- The automatic-RLS helper only needs to run as an event trigger, never through the public API.
revoke execute on function public.rls_auto_enable() from public, anon, authenticated;
