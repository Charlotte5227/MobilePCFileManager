$ErrorActionPreference = 'Stop'
$project = Join-Path $PSScriptRoot '..\src\MobilePCFileManager.Server\MobilePCFileManager.Server.csproj'
dotnet run --project $project --configuration Release
