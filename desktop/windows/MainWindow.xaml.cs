using Microsoft.Win32;
using System;
using System.Collections.Generic;
using System.Windows;

namespace RayX.Windows
{
    public partial class MainWindow : Window
    {
        private readonly List<string> _selectedFiles = new List<string>();
        private bool _receiverStarted;

        public MainWindow()
        {
            InitializeComponent();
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
                ? System.IO.Path.GetFileName(_selectedFiles[0])
                : _selectedFiles.Count + " files selected";

            ActivityText.Text = "Files selected and ready for a connection layer.";
        }

        private void StartReceiveButton_Click(object sender, RoutedEventArgs e)
        {
            _receiverStarted = !_receiverStarted;
            ReceiveStatusText.Text = _receiverStarted
                ? "Receiver requested. Network listener is not wired yet."
                : "Receiver is stopped";
            StartReceiveButton.Content = _receiverStarted ? "Stop receiving" : "Start receiving";
            ActivityText.Text = _receiverStarted
                ? "Receive mode UI is active; transfer service is the next implementation step."
                : "Receive mode stopped.";
        }
    }
}