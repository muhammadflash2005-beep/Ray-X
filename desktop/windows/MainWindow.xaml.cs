using Microsoft.Win32;
using System;
using System.Collections.Generic;
using System.IO;
using System.Diagnostics;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Media;

namespace RayX.Windows
{
    public partial class MainWindow : Window
    {
        private readonly List<string> _selectedFiles = new List<string>();
        private PcConnectClient _client;
        private CancellationTokenSource _transferCancellation;
        private readonly WindowsUpdateClient _updateClient = new WindowsUpdateClient();
        private WindowsUpdateInfo _availableUpdate;
        private CancellationTokenSource _updateCancellation;
        private bool _updateCheckStarted;

        public MainWindow()
        {
            InitializeComponent();
            CurrentVersionText.Text = "v" + _updateClient.CurrentVersion;
        }

        private async void Window_Loaded(object sender, RoutedEventArgs e)
        {
            if (_updateCheckStarted) return;
            _updateCheckStarted = true;
            await CheckForUpdatesAsync(false);
        }

        private async void CheckUpdatesButton_Click(object sender, RoutedEventArgs e)
        {
            await CheckForUpdatesAsync(true);
        }

        private async Task CheckForUpdatesAsync(bool showCheckingMessage)
        {
            if (_updateCancellation != null) return;
            CheckUpdatesButton.IsEnabled = false;
            DownloadUpdateButton.IsEnabled = false;
            if (showCheckingMessage) UpdateStatusText.Text = "Checking GitHub for Windows updates…";
            UpdateNotesText.Text = "";
            try
            {
                var update = await _updateClient.CheckAsync(CancellationToken.None);
                _availableUpdate = update;
                if (update == null)
                {
                    UpdateStatusText.Text = "Ray-X is up to date (v" + _updateClient.CurrentVersion + ").";
                }
                else
                {
                    UpdateStatusText.Text = "Version " + update.Version + " is available.";
                    UpdateNotesText.Text = update.Notes;
                    DownloadUpdateButton.IsEnabled = true;
                }
            }
            catch (Exception ex)
            {
                UpdateStatusText.Text = "Could not check for updates. " + ex.Message;
            }
            finally
            {
                CheckUpdatesButton.IsEnabled = true;
            }
        }

        private async void DownloadUpdateButton_Click(object sender, RoutedEventArgs e)
        {
            if (_availableUpdate == null || _updateCancellation != null) return;
            _updateCancellation = new CancellationTokenSource();
            CheckUpdatesButton.IsEnabled = false;
            DownloadUpdateButton.IsEnabled = false;
            CancelUpdateButton.Visibility = Visibility.Visible;
            UpdateProgress.Visibility = Visibility.Visible;
            UpdateProgress.Value = 0;
            UpdateProgressText.Text = "Preparing secure download…";
            UpdateStatusText.Text = "Downloading Ray-X " + _availableUpdate.Version + "…";
            try
            {
                var progress = new Progress<UpdateDownloadProgress>(value =>
                {
                    if (value.Total > 0)
                    {
                        UpdateProgress.Value = Math.Min(100, value.Received * 100.0 / value.Total);
                        UpdateProgressText.Text = (value.Received / 1024.0 / 1024.0).ToString("0.0") + " MB of " +
                            (value.Total / 1024.0 / 1024.0).ToString("0.0") + " MB";
                    }
                    else
                    {
                        UpdateProgressText.Text = (value.Received / 1024.0).ToString("0") + " KB downloaded";
                    }
                });
                var downloaded = await _updateClient.DownloadAsync(_availableUpdate, progress, _updateCancellation.Token);
                UpdateProgress.Value = 100;
                UpdateProgressText.Text = "Download and SHA-256 verification complete.";
                var answer = MessageBox.Show(
                    "Ray-X " + _availableUpdate.Version + " is ready. Install it now? Ray-X will close and reopen after the update.",
                    "Ray-X update ready", MessageBoxButton.YesNo, MessageBoxImage.Information);
                if (answer == MessageBoxResult.Yes)
                {
                    var currentExecutable = Process.GetCurrentProcess().MainModule.FileName;
                    WindowsUpdateInstaller.Start(downloaded, currentExecutable, Process.GetCurrentProcess().Id);
                    Application.Current.Shutdown();
                }
                else
                {
                    UpdateStatusText.Text = "Update downloaded and verified. Install it the next time you're ready.";
                    UpdateNotesText.Text = "Downloaded file: " + downloaded;
                }
            }
            catch (OperationCanceledException)
            {
                UpdateStatusText.Text = "Update download cancelled.";
                UpdateProgressText.Text = "";
            }
            catch (Exception ex)
            {
                UpdateStatusText.Text = "Update failed: " + ex.Message;
                UpdateProgressText.Text = "";
            }
            finally
            {
                if (_updateCancellation != null)
                {
                    _updateCancellation.Dispose();
                    _updateCancellation = null;
                }
                CancelUpdateButton.Visibility = Visibility.Collapsed;
                CheckUpdatesButton.IsEnabled = true;
                DownloadUpdateButton.IsEnabled = _availableUpdate != null;
            }
        }

        private void CancelUpdateButton_Click(object sender, RoutedEventArgs e)
        {
            if (_updateCancellation != null) _updateCancellation.Cancel();
        }

        private async void ConnectButton_Click(object sender, RoutedEventArgs e)
        {
            if (_client != null)
            {
                _client = null;
                PhoneFilesList.ItemsSource = null;
                SetConnectedState(false);
                ActivityText.Text = "Disconnected from the Android phone.";
                return;
            }

            try
            {
                _client = new PcConnectClient(PhoneAddressInput.Text, PinInput.Password);
                ConnectButton.IsEnabled = false;
                ActivityText.Text = "Connecting to Android PC Connect…";
                var files = await _client.ListFilesAsync(CancellationToken.None);
                PhoneFilesList.ItemsSource = files;
                SetConnectedState(true);
                ActivityText.Text = "Connected. " + files.Count + " received file(s) found on the phone.";
                SendFilesButton.IsEnabled = _selectedFiles.Count > 0;
                RefreshFilesButton.IsEnabled = true;
                DownloadFileButton.IsEnabled = PhoneFilesList.SelectedItem != null;
            }
            catch (Exception ex)
            {
                _client = null;
                SetConnectedState(false);
                ActivityText.Text = ex.Message;
            }
            finally
            {
                ConnectButton.IsEnabled = true;
            }
        }

        private void SetConnectedState(bool connected)
        {
            ConnectionStatusText.Text = connected ? "Connected to phone" : "Not connected";
            ConnectionStatusDot.Fill = connected ? new SolidColorBrush(Color.FromRgb(66, 190, 115)) : new SolidColorBrush(Color.FromRgb(224, 164, 59));
            ConnectButton.Content = connected ? "Disconnect" : "Connect";
            RefreshFilesButton.IsEnabled = connected;
            DownloadFileButton.IsEnabled = connected && PhoneFilesList.SelectedItem != null;
            SendFilesButton.IsEnabled = connected && _selectedFiles.Count > 0;
        }

        private void ChooseFilesButton_Click(object sender, RoutedEventArgs e)
        {
            var dialog = new OpenFileDialog
            {
                Title = "Choose files to send",
                Multiselect = true,
                CheckFileExists = true
            };

            if (dialog.ShowDialog(this) != true)
                return;

            _selectedFiles.Clear();
            _selectedFiles.AddRange(dialog.FileNames);
            SelectedFilesText.Text = _selectedFiles.Count == 1
                ? Path.GetFileName(_selectedFiles[0])
                : _selectedFiles.Count + " files selected";
            SendFilesButton.IsEnabled = _client != null && _selectedFiles.Count > 0;
            ActivityText.Text = "Selected " + _selectedFiles.Count + " file(s).";
            TransferProgress.Value = 0;
        }

        private async void SendFilesButton_Click(object sender, RoutedEventArgs e)
        {
            if (_client == null || _selectedFiles.Count == 0) return;
            await RunTransferAsync(async token =>
            {
                for (var index = 0; index < _selectedFiles.Count; index++)
                {
                    token.ThrowIfCancellationRequested();
                    var path = _selectedFiles[index];
                    var total = new FileInfo(path).Length;
                    ActivityText.Text = "Sending " + Path.GetFileName(path) + " (" + (index + 1) + " of " + _selectedFiles.Count + ")…";
                    var progress = new Progress<long>(sent => TransferProgress.Value = total == 0 ? 100 : Math.Min(100, sent * 100.0 / total));
                    await _client.UploadFileAsync(path, progress, token);
                }
                ActivityText.Text = "Sent " + _selectedFiles.Count + " file(s) to the phone.";
                TransferProgress.Value = 100;
                await RefreshPhoneFilesAsync(token);
            });
        }

        private async void RefreshFilesButton_Click(object sender, RoutedEventArgs e)
        {
            if (_client == null) return;
            try
            {
                await RefreshPhoneFilesAsync(CancellationToken.None);
                ActivityText.Text = "Phone file list refreshed.";
            }
            catch (Exception ex) { ActivityText.Text = ex.Message; }
        }

        private void PhoneFilesList_SelectionChanged(object sender, System.Windows.Controls.SelectionChangedEventArgs e)
        {
            DownloadFileButton.IsEnabled = _client != null && PhoneFilesList.SelectedItem != null;
        }

        private async void DownloadFileButton_Click(object sender, RoutedEventArgs e)
        {
            if (_client == null || !(PhoneFilesList.SelectedItem is PhoneFile selected)) return;
            await RunTransferAsync(async token =>
            {
                var folder = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "Downloads", "Ray-X");
                var progress = new Progress<long>(received => TransferProgress.Value = selected.Size <= 0 ? 0 : Math.Min(100, received * 100.0 / selected.Size));
                var saved = await _client.DownloadFileAsync(selected, folder, progress, token);
                TransferProgress.Value = 100;
                ActivityText.Text = "Downloaded " + Path.GetFileName(saved) + " to " + folder + ".";
            });
        }

        private async Task RefreshPhoneFilesAsync(CancellationToken token)
        {
            var files = await _client.ListFilesAsync(token);
            PhoneFilesList.ItemsSource = files;
            DownloadFileButton.IsEnabled = _client != null && PhoneFilesList.SelectedItem != null;
        }

        private async Task RunTransferAsync(Func<CancellationToken, Task> transfer)
        {
            if (_transferCancellation != null) return;
            _transferCancellation = new CancellationTokenSource();
            CancelTransferButton.Visibility = Visibility.Visible;
            ConnectButton.IsEnabled = false;
            SendFilesButton.IsEnabled = false;
            DownloadFileButton.IsEnabled = false;
            ChooseFilesButton.IsEnabled = false;
            RefreshFilesButton.IsEnabled = false;
            TransferProgress.Value = 0;
            try
            {
                await transfer(_transferCancellation.Token);
            }
            catch (OperationCanceledException)
            {
                ActivityText.Text = "Transfer cancelled.";
            }
            catch (Exception ex)
            {
                ActivityText.Text = ex.Message;
            }
            finally
            {
                _transferCancellation.Dispose();
                _transferCancellation = null;
                CancelTransferButton.Visibility = Visibility.Collapsed;
                ConnectButton.IsEnabled = true;
                ChooseFilesButton.IsEnabled = true;
                SendFilesButton.IsEnabled = _client != null && _selectedFiles.Count > 0;
                RefreshFilesButton.IsEnabled = _client != null;
                DownloadFileButton.IsEnabled = _client != null && PhoneFilesList.SelectedItem != null;
            }
        }

        private void CancelTransferButton_Click(object sender, RoutedEventArgs e)
        {
            if (_transferCancellation != null)
                _transferCancellation.Cancel();
        }
    }
}