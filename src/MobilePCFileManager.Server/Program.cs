using System.Diagnostics;
using System.Net;
using System.Security.Cryptography;
using System.Text;
using Microsoft.AspNetCore.Http.Features;
using Microsoft.AspNetCore.StaticFiles;

var builder = WebApplication.CreateBuilder(args);
var port = int.TryParse(Environment.GetEnvironmentVariable("MOBILE_PC_FILE_MANAGER_PORT"), out var configuredPort)
    ? configuredPort : 5187;
builder.WebHost.UseUrls($"http://0.0.0.0:{port}");
builder.Services.Configure<FormOptions>(o => o.MultipartBodyLengthLimit = 0);

var app = builder.Build();
var token = LoadOrCreateToken();
var contentTypes = new FileExtensionContentTypeProvider();
var pcOnlyExtensions = new HashSet<string>(StringComparer.OrdinalIgnoreCase)
{
    ".exe", ".msi", ".msp", ".appx", ".msix", ".bat", ".cmd", ".com", ".scr", ".ps1", ".psm1",
    ".psd1", ".ps1xml", ".vbs", ".vbe", ".hta", ".reg", ".lnk", ".url", ".jar", ".sh", ".dll", ".sys",
    ".iso", ".rom", ".nes", ".gba", ".gbc", ".nds", ".xci", ".nsp", ".pak", ".unity3d"
};
var forceDownloadExtensions = new HashSet<string>(StringComparer.OrdinalIgnoreCase)
{
    ".html", ".htm", ".svg", ".xml", ".js", ".mjs", ".wasm", ".xhtml"
};

app.UseDefaultFiles();
app.UseStaticFiles();

app.Use(async (context, next) =>
{
    if (!context.Request.Path.StartsWithSegments("/api"))
    {
        await next();
        return;
    }

    var address = context.Connection.RemoteIpAddress;
    if (address is null || !IsPrivateAddress(address.MapToIPv4()))
    {
        context.Response.StatusCode = StatusCodes.Status403Forbidden;
        return;
    }

    var supplied = context.Request.Headers.Authorization.ToString();
    if (!supplied.StartsWith("Bearer ", StringComparison.OrdinalIgnoreCase) ||
        !CryptographicOperations.FixedTimeEquals(
            Encoding.UTF8.GetBytes(supplied[7..]), Encoding.UTF8.GetBytes(token)))
    {
        context.Response.StatusCode = StatusCodes.Status401Unauthorized;
        return;
    }

    context.Response.Headers.CacheControl = "no-store";
    context.Response.Headers["X-Content-Type-Options"] = "nosniff";
    await next();
});

app.MapGet("/api/drives", () => Results.Ok(DriveInfo.GetDrives()
    .Where(d => d.IsReady)
    .Select(d => new DriveItem(d.Name, d.Name, d.DriveType.ToString(), SafeDriveLabel(d))
    {
        Length = d.TotalSize,
        Modified = null
    })));

app.MapGet("/api/list", (string? path) =>
{
    var target = string.IsNullOrWhiteSpace(path) ? null : NormalizePath(path);
    if (target is null)
    {
        return Results.Ok(new DirectoryListing(null, DriveInfo.GetDrives()
            .Where(d => d.IsReady)
            .Select(d => new DriveItem(d.Name, d.Name, d.DriveType.ToString(), SafeDriveLabel(d)))
            .OrderBy(d => d.Name, StringComparer.OrdinalIgnoreCase).ToArray()));
    }

    if (!Directory.Exists(target)) return Results.NotFound(new { error = "Folder not found or inaccessible." });
    try
    {
        var entries = new List<DriveItem>();
        foreach (var directory in Directory.EnumerateDirectories(target))
        {
            try
            {
                var info = new DirectoryInfo(directory);
                entries.Add(new DriveItem(info.Name, info.FullName, "Folder", null) { Modified = info.LastWriteTimeUtc });
            }
            catch (UnauthorizedAccessException) { }
            catch (IOException) { }
        }
        foreach (var file in Directory.EnumerateFiles(target))
        {
            try
            {
                var info = new FileInfo(file);
                entries.Add(new DriveItem(info.Name, info.FullName, "File", null)
                {
                    Length = info.Length,
                    Modified = info.LastWriteTimeUtc
                });
            }
            catch (UnauthorizedAccessException) { }
            catch (IOException) { }
        }
        return Results.Ok(new DirectoryListing(target, entries
            .OrderBy(e => e.Kind == "Folder" ? 0 : 1)
            .ThenBy(e => e.Name, StringComparer.OrdinalIgnoreCase).ToArray()));
    }
    catch (UnauthorizedAccessException) { return Results.Problem("Windows denied access to this folder.", statusCode: 403); }
    catch (IOException ex) { return Results.Problem(ex.Message, statusCode: 400); }
});

app.MapGet("/api/file", (string path) =>
{
    var target = NormalizePath(path);
    if (target is null || !File.Exists(target)) return Results.NotFound();
    var fileName = Path.GetFileName(target);
    if (pcOnlyExtensions.Contains(Path.GetExtension(fileName)))
        return Results.Problem("This file type can only be opened on the PC.", statusCode: 403);
    var contentType = contentTypes.TryGetContentType(fileName, out var type) ? type : "application/octet-stream";
    var extension = Path.GetExtension(fileName);
    var download = extension.Equals(".apk", StringComparison.OrdinalIgnoreCase) ||
                   forceDownloadExtensions.Contains(extension) || contentType == "application/octet-stream";
    return Results.File(target, contentType, fileDownloadName: download ? fileName : null, enableRangeProcessing: true);
});

app.MapPost("/api/open-on-pc", (PathRequest request) =>
{
    var target = NormalizePath(request.Path);
    if (target is null || (!File.Exists(target) && !Directory.Exists(target))) return Results.NotFound();
    try
    {
        var start = new ProcessStartInfo { FileName = target, UseShellExecute = true };
        Process.Start(start);
        return Results.Ok(new { opened = target });
    }
    catch (Exception ex) when (ex is InvalidOperationException or System.ComponentModel.Win32Exception or IOException)
    {
        return Results.Problem($"Windows could not open this item: {ex.Message}", statusCode: 400);
    }
});

app.MapPost("/api/mkdir", (CreateFolderRequest request) =>
{
    var parent = NormalizePath(request.Parent);
    if (parent is null || !Directory.Exists(parent)) return Results.NotFound();
    var name = ValidateName(request.Name);
    if (name is null) return Results.BadRequest(new { error = "Invalid folder name." });
    var destination = Path.Combine(parent, name);
    if (Directory.Exists(destination) || File.Exists(destination)) return Results.Conflict(new { error = "An item with that name already exists." });
    Directory.CreateDirectory(destination);
    return Results.Ok(new { path = destination });
});

app.MapPost("/api/rename", (RenameRequest request) =>
{
    var source = NormalizePath(request.Path);
    if (source is null || (!File.Exists(source) && !Directory.Exists(source))) return Results.NotFound();
    var name = ValidateName(request.NewName);
    if (name is null) return Results.BadRequest(new { error = "Invalid name." });
    var destination = Path.Combine(Path.GetDirectoryName(source)!, name);
    if (File.Exists(destination) || Directory.Exists(destination)) return Results.Conflict(new { error = "An item with that name already exists." });
    if (Directory.Exists(source)) Directory.Move(source, destination); else File.Move(source, destination);
    return Results.Ok(new { path = destination });
});

app.MapPost("/api/move", (MoveRequest request) =>
{
    var source = NormalizePath(request.Path);
    var destinationFolder = NormalizePath(request.DestinationFolder);
    if (source is null || (!File.Exists(source) && !Directory.Exists(source))) return Results.NotFound(new { error = "Source not found." });
    if (destinationFolder is null || !Directory.Exists(destinationFolder)) return Results.NotFound(new { error = "Destination folder not found." });
    if (Directory.Exists(source) && IsSameOrChild(destinationFolder, source)) return Results.BadRequest(new { error = "A folder cannot be moved into itself or one of its children." });
    var destination = Path.Combine(destinationFolder, Path.GetFileName(source.TrimEnd(Path.DirectorySeparatorChar)));
    if (File.Exists(destination) || Directory.Exists(destination)) return Results.Conflict(new { error = "An item with that name already exists at the destination." });
    if (Directory.Exists(source)) Directory.Move(source, destination); else File.Move(source, destination);
    return Results.Ok(new { path = destination });
});

app.MapPost("/api/power/shutdown", () =>
{
    _ = Task.Run(async () =>
    {
        await Task.Delay(TimeSpan.FromSeconds(3));
        using var shutdown = new Process();
        shutdown.StartInfo = new ProcessStartInfo { FileName = "shutdown.exe", UseShellExecute = false, CreateNoWindow = true };
        shutdown.StartInfo.ArgumentList.Add("/s");
        shutdown.StartInfo.ArgumentList.Add("/t");
        shutdown.StartInfo.ArgumentList.Add("0");
        try { shutdown.Start(); }
        catch (Exception ex) { Console.Error.WriteLine($"Shutdown request failed: {ex.Message}"); }
    });
    return Results.Accepted("/api/power/shutdown", new { scheduled = true, delaySeconds = 3 });
});

app.MapGet("/api/status", () => Results.Ok(new { version = "0.1.0", computer = Environment.MachineName }));

Console.WriteLine("MobilePCFileManager Agent is running.");
Console.WriteLine($"Port: {port}");
Console.WriteLine($"Access token: {token}");
Console.WriteLine("Open the local URL shown below on the PC. Configure a Private-profile firewall rule for home Wi-Fi and a Tailscale-interface rule for remote access.");
Console.WriteLine($"Local: http://127.0.0.1:{port}");
await app.RunAsync();

static string LoadOrCreateToken()
{
    var directory = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "MobilePCFileManager");
    Directory.CreateDirectory(directory);
    var path = Path.Combine(directory, "access-token.txt");
    if (File.Exists(path)) return File.ReadAllText(path).Trim();
    var value = Convert.ToBase64String(RandomNumberGenerator.GetBytes(32)).TrimEnd('=').Replace('+', '-').Replace('/', '_');
    File.WriteAllText(path, value, Encoding.UTF8);
    return value;
}

static string? NormalizePath(string path)
{
    try
    {
        if (string.IsNullOrWhiteSpace(path) || path.StartsWith("\\\\.\\", StringComparison.Ordinal) || path.StartsWith("\\\\?\\", StringComparison.Ordinal)) return null;
        var full = Path.GetFullPath(path);
        if (full.Length < 3 || !char.IsAsciiLetter(full[0]) || full[1] != ':' || full[2] != '\\') return null;
        return full;
    }
    catch (Exception ex) when (ex is ArgumentException or NotSupportedException or PathTooLongException) { return null; }
}

static bool IsPrivateAddress(IPAddress address)
{
    if (IPAddress.IsLoopback(address)) return true;
    var bytes = address.GetAddressBytes();
    if (bytes.Length != 4) return false;
    return bytes[0] == 10 ||
           bytes[0] == 192 && bytes[1] == 168 ||
           bytes[0] == 172 && bytes[1] is >= 16 and <= 31 ||
           bytes[0] == 100 && bytes[1] is >= 64 and <= 127;
}

static string? ValidateName(string name)
{
    if (string.IsNullOrWhiteSpace(name) || name is "." or ".." || name.IndexOfAny(Path.GetInvalidFileNameChars()) >= 0 ||
        name.Contains(Path.DirectorySeparatorChar) || name.Contains(Path.AltDirectorySeparatorChar)) return null;
    return name.Trim();
}

static bool IsSameOrChild(string candidate, string parent)
{
    var normalizedParent = parent.TrimEnd(Path.DirectorySeparatorChar) + Path.DirectorySeparatorChar;
    return candidate.Equals(parent, StringComparison.OrdinalIgnoreCase) || candidate.StartsWith(normalizedParent, StringComparison.OrdinalIgnoreCase);
}

static string SafeDriveLabel(DriveInfo drive)
{
    try { return $"{drive.VolumeLabel} ({drive.DriveType})"; }
    catch (IOException) { return drive.DriveType.ToString(); }
    catch (UnauthorizedAccessException) { return drive.DriveType.ToString(); }
}

record DriveItem(string Name, string Path, string Kind, string? Detail)
{
    public long? Length { get; init; }
    public DateTime? Modified { get; init; }
}
record DirectoryListing(string? Path, DriveItem[] Items);
record PathRequest(string Path);
record CreateFolderRequest(string Parent, string Name);
record RenameRequest(string Path, string NewName);
record MoveRequest(string Path, string DestinationFolder);
