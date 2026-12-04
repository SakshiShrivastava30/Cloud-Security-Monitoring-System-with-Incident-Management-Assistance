
import { useEffect, useState } from "react";
import "./CloudProviderStatus.css";

const API =
  import.meta.env.VITE_API_BASE_URL || "http://localhost:8080";

function getProvider(provider) {
  const value = String(provider || "").trim().toLowerCase();

  if (["aws", "amazon", "amazon web services"].includes(value)) {
    return "AWS";
  }

  if (["azure", "microsoft azure"].includes(value)) {
    return "Azure";
  }

  if (
    ["gcp", "google cloud", "google cloud platform"].includes(value)
  ) {
    return "Google Cloud";
  }

  return null;
}

function CloudProviderStatus() {
  const [assets, setAssets] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  useEffect(() => {
    let active = true;

    async function fetchAssets() {
      try {
        const token =
          sessionStorage.getItem("token") ||
          sessionStorage.getItem("jwtToken") ||
          localStorage.getItem("token") ||
          "";

        const response = await fetch(`${API}/api/assets`, {
          headers: token
            ? {
                Authorization: `Bearer ${token.replace(
                  /^Bearer\s+/i,
                  ""
                )}`,
              }
            : {},
        });

        if (!response.ok) {
          throw new Error(`Unable to fetch assets (${response.status})`);
        }

        const data = await response.json();

        const records = Array.isArray(data)
          ? data
          : data?.content || data?.assets || data?.data || [];

        if (active) {
          setAssets(records);
          setError("");
        }
      } catch (err) {
        if (active) {
          setError(err.message || "Unable to load cloud assets.");
        }
      } finally {
        if (active) {
          setLoading(false);
        }
      }
    }

    fetchAssets();

    return () => {
      active = false;
    };
  }, []);

  const providers = ["AWS", "Azure", "Google Cloud"];

  const providerData = providers.map((provider) => {
    const providerAssets = assets.filter(
      (asset) => getProvider(asset.provider) === provider
    );

    const totalRisk = providerAssets.reduce(
      (sum, asset) => sum + (Number(asset.riskScore) || 0),
      0
    );

    const averageRisk = providerAssets.length
      ? Math.round(totalRisk / providerAssets.length)
      : 0;

    const health = providerAssets.length
      ? Math.max(0, Math.min(100, 100 - averageRisk))
      : 0;

    let status = "No Resources";
    let statusColor = "#94a3b8";

    if (providerAssets.length > 0) {
      if (averageRisk >= 70) {
        status = "Critical";
        statusColor = "#ff4757";
      } else if (averageRisk >= 40) {
        status = "Warning";
        statusColor = "#f59e0b";
      } else {
        status = "Healthy";
        statusColor = "#10b981";
      }
    }

    return {
      provider,
      count: providerAssets.length,
      health,
      status,
      statusColor,
    };
  });

  if (loading) {
    return (
      <div className="cloud-provider-status">
        <h2>Cloud Provider Status</h2>
        <p>Loading cloud provider data...</p>
      </div>
    );
  }

  return (
    <div className="cloud-provider-status">
      <div className="cloud-provider-heading">
        <h2>Cloud Provider Status</h2>
        <p>
          Based on registered assets and their calculated risk scores.
        </p>
      </div>

      {error && <p className="cloud-provider-error">{error}</p>}

      <div className="cloud-provider-grid">
        {providerData.map((item) => (
          <div
            className="cloud-provider-card"
            key={item.provider}
            style={{ borderColor: item.statusColor }}
          >
            <h3>{item.provider}</h3>

            <p>
              {item.count}{" "}
              {item.count === 1 ? "resource" : "resources"}
            </p>

            {item.count > 0 ? (
              <>
                <strong>{item.health}%</strong>

                <div className="provider-health-track">
                  <div
                    className="provider-health-fill"
                    style={{
                      width: `${item.health}%`,
                      background: item.statusColor,
                    }}
                  />
                </div>

                <div
                  className="provider-status-label"
                  style={{ color: item.statusColor }}
                >
                  <span
                    className="provider-status-dot"
                    style={{ background: item.statusColor }}
                  />
                  {item.status}
                </div>
              </>
            ) : (
              <div className="provider-status-label">
                No registered assets
              </div>
            )}
          </div>
        ))}
      </div>
    </div>
  );
}

export default CloudProviderStatus;
