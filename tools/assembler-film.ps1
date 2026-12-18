<#
Assemble un film enregistre par le client de demonstration (run/client/film : images JPEG, frames.txt, audio.wav facultatif)
en MP4 H.264 (30 images/s) dans build/<Nom>.mp4. A lancer sur la machine qui a ffmpeg (le mini PC) :
  powershell -File tools\assembler-film.ps1 -Nom film-dj
#>
param([Parameter(Mandatory)][string]$Nom)
$ErrorActionPreference = 'Stop'
$racine = Split-Path -Parent $PSScriptRoot
$film = Join-Path $racine 'run\client\film'
$sortie = Join-Path $racine "build\$Nom.mp4"
Set-Location $film
if (Test-Path 'audio.wav') {
    ffmpeg -hide_banner -loglevel error -y -f concat -safe 0 -i frames.txt -i audio.wav -vf "fps=30,format=yuv420p" -c:v libx264 -preset medium -crf 24 -c:a aac -b:a 192k -shortest $sortie
} else {
    ffmpeg -hide_banner -loglevel error -y -f concat -safe 0 -i frames.txt -vf "fps=30,format=yuv420p" -c:v libx264 -preset medium -crf 24 $sortie
}
Get-Item $sortie | Select-Object Name, Length
