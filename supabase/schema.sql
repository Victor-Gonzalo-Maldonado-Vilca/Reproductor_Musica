-- Nube personal de Nocturne (Supabase).
-- Pegar todo en: Supabase > SQL Editor > New query > Run.

-- ---------- Tabla con la información de cada canción ----------
create table public.cloud_songs (
  id           uuid primary key default gen_random_uuid(),
  owner        uuid not null default auth.uid() references auth.users (id) on delete cascade,
  title        text not null,
  artist       text,
  album        text,
  duration_ms  bigint not null default 0,
  mime_type    text,
  size_bytes   bigint not null default 0,
  storage_path text not null unique,  -- "<id del usuario>/<archivo>" dentro del bucket "music"
  created_at   timestamptz not null default now()
);

-- Seguridad por fila (RLS): cada usuario solo ve y toca SUS canciones.
-- Sin esto, cualquiera con la clave pública de la app podría leer la tabla.
alter table public.cloud_songs enable row level security;

create policy "ver mis canciones" on public.cloud_songs
  for select using (owner = (select auth.uid()));
create policy "agregar mis canciones" on public.cloud_songs
  for insert with check (owner = (select auth.uid()));
create policy "editar mis canciones" on public.cloud_songs
  for update using (owner = (select auth.uid()));
create policy "borrar mis canciones" on public.cloud_songs
  for delete using (owner = (select auth.uid()));

-- ---------- Bucket PRIVADO para los archivos de audio ----------
insert into storage.buckets (id, name, public) values ('music', 'music', false);

-- Cada usuario solo puede leer, subir y borrar dentro de su carpeta (la que se llama como su id).
create policy "leer mis archivos" on storage.objects
  for select using (bucket_id = 'music' and (storage.foldername(name))[1] = (select auth.uid())::text);
create policy "subir mis archivos" on storage.objects
  for insert with check (bucket_id = 'music' and (storage.foldername(name))[1] = (select auth.uid())::text);
create policy "borrar mis archivos" on storage.objects
  for delete using (bucket_id = 'music' and (storage.foldername(name))[1] = (select auth.uid())::text);
