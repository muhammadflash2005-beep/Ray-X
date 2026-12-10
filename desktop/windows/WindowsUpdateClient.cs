using System;
using System.IO;
using System.Net;
using System.Runtime.Serialization;
using System.Runtime.Serialization.Json;
using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using System.Threading.Tasks;

namespace RayX.Windows
{
    [DataContract]
    internal sealed class WindowsUpdateManifest
    {
        [DataMember(Name = "version")] public string Version { get; set; }
        [DataMember(Name = "notes")] public string Notes { get; set; }
        [DataMember(Name = "x64_url")] public string X64Url { get; set; }
        [DataMember(Name = "x64_sha256")] public string X64Sha256 { get; set; }
        [DataMember(Name = "x86_url")] public string X86Url { get; set; }
        [DataMember(Name = "x86_sha256")] public string X86Sha256 { get; set; }
    }

    internal sealed class WindowsUpdateInfo
    {
        public string Version { get; set; }
        public string Notes { get; set; }
        public string DownloadUrl { get; set; }
        public string Sha256 { get; set; }
    }

    internal sealed class UpdateDownloadProgress
    {
        public long Received { get; set; }
        public long Total { get; set; }
    }

    internal sealed class WindowsUpdateClient
    {
        private const string ManifestUrl = "https://raw.githubusercontent.com/muhammadflash2005-beep/Ray-X/desktop/windows-foundation/windows-update.json";

        public string CurrentVersion
        {
            get { return typeof(WindowsUpdateClient).Assembly.GetName().Version.ToString(3); }
        }

        public async Task<WindowsUpdateInfo> CheckAsync(CancellationToken cancellationToken)
        {
            var request = (HttpWebRequest)WebRequest.Create(ManifestUrl);
            request.Method = "GET";
            request.UserAgent = "Ray-X-Windows";
            request.Headers[HttpRequestHeader.CacheControl] = "no-cache";
            request.Timeout = 15000;
            request.ReadWriteTimeout = 15000;

            using (cancellationToken.Register(() => request.Abort()))
            using (var response = (HttpWebResponse)await request.GetResponseAsync().ConfigureAwait(false))
            {
                if (response.StatusCode != HttpStatusCode.OK)
                    throw new InvalidOperationException("Update server returned HTTP " + (int)response.StatusCode + ".");

                WindowsUpdateManifest manifest;
                var serializer = new DataContractJsonSerializer(typeof(WindowsUpdateManifest));
                using (var stream = response.GetResponseStream())
                {
                    if (stream == null) throw new InvalidDataException("The update manifest was empty.");
                    manifest = (WindowsUpdateManifest)serializer.ReadObject(stream);
                }

                if (manifest == null || !IsValidVersion(manifest.Version))
                    throw new InvalidDataException("The Windows update manifest has an invalid version.");

                if (!IsNewerVersion(manifest.Version, CurrentVersion))
                    return null;

                var is64Bit = Environment.Is64BitOperatingSystem;
                var url = is64Bit ? manifest.X64Url : manifest.X86Url;
                var hash = is64Bit ? manifest.X64Sha256 : manifest.X86Sha256;
                ValidateDownload(url, hash);

                return new WindowsUpdateInfo
                {
                    Version = manifest.Version,
                    Notes = manifest.Notes ?? "A new Ray-X Windows version is available.",
                    DownloadUrl = url,
                    Sha256 = hash
                };
            }
        }

        public async Task<string> DownloadAsync(WindowsUpdateInfo update, IProgress<UpdateDownloadProgress> progress, CancellationToken cancellationToken)
        {
            if (update == null) throw new ArgumentNullException("update");
            ValidateDownload(update.DownloadUrl, update.Sha256);

            var folder = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Ray-X", "Updates");
            Directory.CreateDirectory(folder);
            var finalPath = Path.Combine(folder, "Ray-X-Windows-" + update.Version + ".exe");
            var temporaryPath = finalPath + ".part";
            var request = (HttpWebRequest)WebRequest.Create(update.DownloadUrl);
            request.Method = "GET";
            request.UserAgent = "Ray-X-Windows-Updater";
            request.Timeout = 30000;
            request.ReadWriteTimeout = 30000;

            try
            {
                using (cancellationToken.Register(() => request.Abort()))
                using (var response = (HttpWebResponse)await request.GetResponseAsync().ConfigureAwait(false))
                {
                    if (response.StatusCode != HttpStatusCode.OK)
                        throw new InvalidOperationException("Download server returned HTTP " + (int)response.StatusCode + ".");

                    var total = response.ContentLength;
                    long received = 0;
                    using (var input = response.GetResponseStream())
                    using (var output = new FileStream(temporaryPath, FileMode.Create, FileAccess.Write, FileShare.None, 65536, true))
                    {
                        if (input == null) throw new InvalidDataException("The update download was empty.");
                        var buffer = new byte[65536];
                        int count;
                        while ((count = await input.ReadAsync(buffer, 0, buffer.Length, cancellationToken).ConfigureAwait(false)) > 0)
                        {
                            await output.WriteAsync(buffer, 0, count, cancellationToken).ConfigureAwait(false);
                            received += count;
                            if (progress != null) progress.Report(new UpdateDownloadProgress { Received = received, Total = total });
                        }
                        await output.FlushAsync(cancellationToken).ConfigureAwait(false);
                    }

                    if (received < 4096 || (total > 0 && received != total))
                        throw new InvalidDataException("The downloaded update is incomplete.");

                    using (var file = File.OpenRead(temporaryPath))
                    {
                        if (file.ReadByte() != 'M' || file.ReadByte() != 'Z')
                            throw new InvalidDataException("The downloaded file is not a valid Windows executable.");
                    }

                    string actualHash;
                    using (var sha = SHA256.Create())
                    using (var file = File.OpenRead(temporaryPath))
                        actualHash = BitConverter.ToString(sha.ComputeHash(file)).Replace("-", "").ToLowerInvariant();

                    if (!String.Equals(actualHash, update.Sha256, StringComparison.OrdinalIgnoreCase))
                        throw new InvalidDataException("The update's SHA-256 checksum does not match. The file was rejected.");

                    if (File.Exists(finalPath)) File.Delete(finalPath);
                    File.Move(temporaryPath, finalPath);
                    return finalPath;
                }
            }
            catch (WebException) when (cancellationToken.IsCancellationRequested)
            {
                throw new OperationCanceledException(cancellationToken);
            }
            finally
            {
                if (File.Exists(temporaryPath))
                {
                    try { File.Delete(temporaryPath); } catch { }
                }
            }
        }

        internal static bool IsNewerVersion(string latest, string current)
        {
            Version latestVersion, currentVersion;
            if (!Version.TryParse(latest, out latestVersion) || !Version.TryParse(current, out currentVersion))
                return false;
            return latestVersion > currentVersion;
        }

        private static bool IsValidVersion(string value)
        {
            Version parsed;
            return !String.IsNullOrWhiteSpace(value) && Version.TryParse(value, out parsed);
        }

        private static void ValidateDownload(string url, string hash)
        {
            Uri parsed;
            if (!Uri.TryCreate(url, UriKind.Absolute, out parsed) ||
                parsed.Scheme != Uri.UriSchemeHttps ||
                !String.Equals(parsed.Host, "github.com", StringComparison.OrdinalIgnoreCase))
                throw new InvalidDataException("The update manifest contains an unsafe download URL.");

            if (String.IsNullOrWhiteSpace(hash) || !Regex.IsMatch(hash, "^[a-fA-F0-9]{64}$"))
                throw new InvalidDataException("The update manifest is missing a valid SHA-256 checksum.");
        }
    }

    internal static class WindowsUpdateInstaller
    {
        public static void Start(string downloadedExecutable, string currentExecutable, int currentProcessId)
        {
            if (!File.Exists(downloadedExecutable)) throw new FileNotFoundException("Downloaded update not found.", downloadedExecutable);
            if (!File.Exists(currentExecutable)) throw new FileNotFoundException("Current Ray-X executable not found.", currentExecutable);

            var scriptPath = Path.Combine(Path.GetDirectoryName(downloadedExecutable), "install-rayx-update.ps1");
            var source64 = Convert.ToBase64String(Encoding.UTF8.GetBytes(downloadedExecutable));
            var target64 = Convert.ToBase64String(Encoding.UTF8.GetBytes(currentExecutable));
            var script = "$source=[Text.Encoding]::UTF8.GetString([Convert]::FromBase64String('" + source64 + "'))\r\n" +
                         "$target=[Text.Encoding]::UTF8.GetString([Convert]::FromBase64String('" + target64 + "'))\r\n" +
                         "$appPid=" + currentProcessId + "\r\n" +
                         "while (Get-Process -Id $appPid -ErrorAction SilentlyContinue) { Start-Sleep -Milliseconds 500 }\r\n" +
                         "try { Copy-Item -LiteralPath $source -Destination $target -Force -ErrorAction Stop; Start-Process -FilePath $target; Remove-Item -LiteralPath $source -Force -ErrorAction SilentlyContinue } catch { Add-Type -AssemblyName System.Windows.Forms; [System.Windows.Forms.MessageBox]::Show(('Ray-X could not install the update. Make sure its folder is writable, then try again. Details: ' + $_.Exception.Message), 'Ray-X updater', 'OK', 'Error') | Out-Null }\r\n";
            File.WriteAllText(scriptPath, script, new UTF8Encoding(false));

            var start = new System.Diagnostics.ProcessStartInfo
            {
                FileName = "powershell.exe",
                Arguments = "-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File \"" + scriptPath + "\"",
                UseShellExecute = false,
                CreateNoWindow = true,
                WorkingDirectory = Path.GetDirectoryName(currentExecutable)
            };
            System.Diagnostics.Process.Start(start);
        }
    }
}