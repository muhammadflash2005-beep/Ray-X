using Microsoft.VisualStudio.TestTools.UnitTesting;
using RayX.Windows;

namespace RayX.Windows.Tests
{
    [TestClass]
    public class WindowsUpdateClientTests
    {
        [TestMethod]
        public void VersionComparisonUsesNumericComponents()
        {
            Assert.IsTrue(WindowsUpdateClient.IsNewerVersion("0.1.10", "0.1.9"));
            Assert.IsTrue(WindowsUpdateClient.IsNewerVersion("1.0.0", "0.9.99"));
            Assert.IsFalse(WindowsUpdateClient.IsNewerVersion("0.1.0", "0.1.0"));
            Assert.IsFalse(WindowsUpdateClient.IsNewerVersion("0.1.0", "0.1.1"));
        }

        [TestMethod]
        public void InvalidVersionsAreNotTreatedAsUpdates()
        {
            Assert.IsFalse(WindowsUpdateClient.IsNewerVersion("latest", "0.1.0"));
            Assert.IsFalse(WindowsUpdateClient.IsNewerVersion("0.2.0", "unknown"));
            Assert.IsFalse(WindowsUpdateClient.IsNewerVersion("", "0.1.0"));
        }
    }
}
