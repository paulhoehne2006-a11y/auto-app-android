-- Einrichtung für „Konto & Abgleich“ der Auto App.
-- Im Supabase-Dashboard: SQL Editor → New query → alles einfügen → Run. Mehrfach ausführen schadet nicht.

-- 1) Eine Zeile pro Konto mit dem ganzen App-Stand (Tankungen, Service, Rechnungen, ABEs …)
create table if not exists public.app_state (
  user_id    uuid primary key references auth.users (id) on delete cascade,
  data       jsonb not null,
  updated_at timestamptz not null default now()
);

alter table public.app_state enable row level security;

-- Neuere Supabase-Projekte geben neue Tabellen nicht automatisch frei:
-- nur angemeldete Nutzer dürfen (und sehen dank der Regeln unten nur ihre eigene Zeile).
grant select, insert, update on public.app_state to authenticated;
revoke all on public.app_state from anon;

drop policy if exists "Eigenen Stand lesen" on public.app_state;
drop policy if exists "Eigenen Stand anlegen" on public.app_state;
drop policy if exists "Eigenen Stand ändern" on public.app_state;

create policy "Eigenen Stand lesen" on public.app_state
  for select to authenticated using ((select auth.uid()) = user_id);
create policy "Eigenen Stand anlegen" on public.app_state
  for insert to authenticated with check ((select auth.uid()) = user_id);
create policy "Eigenen Stand ändern" on public.app_state
  for update to authenticated using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);

-- 2) Privater Speicher für Scans und PDFs: belege/<user-id>/<datei>
insert into storage.buckets (id, name, public)
values ('belege', 'belege', false)
on conflict (id) do nothing;

drop policy if exists "Eigene Belege lesen" on storage.objects;
drop policy if exists "Eigene Belege hochladen" on storage.objects;
drop policy if exists "Eigene Belege ändern" on storage.objects;
drop policy if exists "Eigene Belege löschen" on storage.objects;

create policy "Eigene Belege lesen" on storage.objects
  for select to authenticated
  using (bucket_id = 'belege' and (storage.foldername(name))[1] = (select auth.uid())::text);
create policy "Eigene Belege hochladen" on storage.objects
  for insert to authenticated
  with check (bucket_id = 'belege' and (storage.foldername(name))[1] = (select auth.uid())::text);
create policy "Eigene Belege ändern" on storage.objects
  for update to authenticated
  using (bucket_id = 'belege' and (storage.foldername(name))[1] = (select auth.uid())::text)
  with check (bucket_id = 'belege' and (storage.foldername(name))[1] = (select auth.uid())::text);
create policy "Eigene Belege löschen" on storage.objects
  for delete to authenticated
  using (bucket_id = 'belege' and (storage.foldername(name))[1] = (select auth.uid())::text);

-- 3) Konto dauerhaft löschen (Knopf „Konto löschen“ in der App).
--    Die App löscht vorher alle eigenen Belege im Speicher; hier gehen Konto und Stand (app_state per cascade) weg.
--    Nur das eigene Konto: auth.uid() ist immer der angemeldete Nutzer.
create or replace function public.delete_own_account()
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
  if auth.uid() is null then
    raise exception 'not signed in';
  end if;
  delete from public.app_state where user_id = auth.uid();
  delete from auth.users where id = auth.uid();
end;
$$;

revoke all on function public.delete_own_account() from public, anon;
grant execute on function public.delete_own_account() to authenticated;

-- 4) „Passwort vergessen“ in der App braucht den Code in der E-Mail (kein SQL):
--    Authentication → Emails → Templates → „Reset Password“ → in den Text einfügen:
--      <p>Dein Code für die Auto App: <strong>{{ .Token }}</strong></p>
