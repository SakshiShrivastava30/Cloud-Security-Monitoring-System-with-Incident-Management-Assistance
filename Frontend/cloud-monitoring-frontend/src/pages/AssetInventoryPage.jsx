
import "../styles/asset-inventory.css";
import { useCallback, useEffect, useMemo, useState } from "react";

import AssetOverview from "../components/asset-inventory/AssetOverview";
import AssetFilters from "../components/asset-inventory/AssetFilters";
import AssetTable from "../components/asset-inventory/AssetTable";
import AssetDetails from "../components/asset-inventory/AssetDetails";
import AddAssetModal from "../components/asset-inventory/AddAssetModal";

const API_URL =
  import.meta.env.VITE_API_BASE_URL || "http://localhost:8080";

// Normalize provider names received from backend.
const normalizeProvider = (value = "") => {
  const providerName = String(value).trim().toLowerCase();

  if (
    providerName.includes("aws") ||
    providerName.includes("amazon")
  ) {
    return "AWS";
  }

  if (providerName.includes("azure")) {
    return "Azure";
  }

  if (
    providerName.includes("gcp") ||
    providerName.includes("google")
  ) {
    return "GCP";
  }

  if (
    providerName.includes("on-premise") ||
    providerName.includes("on premise") ||
    providerName.includes("onpremise")
  ) {
    return "On-Premise";
  }

  return value || "Unknown";
};

const normalizeValue = (value) =>
  String(value ?? "").trim().toLowerCase();

// API helper
async function apiRequest(endpoint, options = {}) {
  const token =
    sessionStorage.getItem("token") ||
    sessionStorage.getItem("jwtToken") ||
    localStorage.getItem("token");

  if (!token) {
    throw new Error("Token missing. Please login again.");
  }

  const cleanToken = token.replace(/^Bearer\s+/i, "");

  const headers = {
    ...(options.body
      ? { "Content-Type": "application/json" }
      : {}),
    ...options.headers,
    Authorization: `Bearer ${cleanToken}`,
  };

  const response = await fetch(`${API_URL}${endpoint}`, {
    ...options,
    headers,
  });

  if (response.status === 401) {
    throw new Error(
      "401 Unauthorized: Your session is invalid or expired. Please login again."
    );
  }

  if (response.status === 403) {
    throw new Error(
      "403 Forbidden: You do not have permission to perform this action."
    );
  }

  if (!response.ok) {
    const errorMessage = await response.text();

    throw new Error(
      errorMessage || `Request failed with status ${response.status}`
    );
  }

  if (response.status === 204) {
    return null;
  }

  const responseText = await response.text();

  if (!responseText) {
    return null;
  }

  try {
    return JSON.parse(responseText);
  } catch {
    return responseText;
  }
}

// Cloud provider cards
const PROVIDERS = [
  {
    id: "AWS",
    name: "Amazon Web Services",
    shortName: "AWS",
    icon: "☁",
    description: "AWS infrastructure assets",
    color: "#f59e0b",
    background: "rgba(245, 158, 11, 0.10)",
  },
  {
    id: "Azure",
    name: "Microsoft Azure",
    shortName: "Azure",
    icon: "◈",
    description: "Azure cloud resources",
    color: "#38bdf8",
    background: "rgba(56, 189, 248, 0.10)",
  },
  {
    id: "GCP",
    name: "Google Cloud",
    shortName: "Google Cloud",
    icon: "◆",
    description: "Google Cloud resources",
    color: "#4ade80",
    background: "rgba(74, 222, 128, 0.10)",
  },
];

function AssetInventoryPage({ initialProvider = "All" }) {
  // Backend assets
  const [assets, setAssets] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  // Filter states
  const [search, setSearch] = useState("");
  const [provider, setProvider] = useState(initialProvider || "All");
  const [type, setType] = useState("All");
  const [criticality, setCriticality] = useState("All");
  const [patchStatus, setPatchStatus] = useState("All");
  const [environment, setEnvironment] = useState("All");

  // Modal states
  const [selectedAsset, setSelectedAsset] = useState(null);
  const [editingAsset, setEditingAsset] = useState(null);
  const [isModalOpen, setIsModalOpen] = useState(false);

  // Reset filters when dashboard provider changes.
  useEffect(() => {
    setProvider(initialProvider || "All");
    setSearch("");
    setType("All");
    setCriticality("All");
    setPatchStatus("All");
    setEnvironment("All");
    setSelectedAsset(null);
  }, [initialProvider]);

  // Fetch assets from backend.
  const fetchAssets = useCallback(async () => {
    try {
      setLoading(true);
      setError("");

      const data = await apiRequest("/api/assets");

      const assetList = Array.isArray(data)
        ? data
        : Array.isArray(data?.content)
          ? data.content
          : Array.isArray(data?.data)
            ? data.data
            : [];

      setAssets(assetList);
    } catch (err) {
      console.error("Error fetching assets:", err);
      setError(err.message || "Unable to fetch assets.");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    fetchAssets();
  }, [fetchAssets]);

  // Provider-wise asset counts.
  const providerCounts = useMemo(() => {
    const counts = {
      AWS: 0,
      Azure: 0,
      GCP: 0,
    };

    assets.forEach((asset) => {
      const normalized = normalizeProvider(asset.provider);

      if (Object.prototype.hasOwnProperty.call(counts, normalized)) {
        counts[normalized]++;
      }
    });

    return counts;
  }, [assets]);

  // Search and filter assets.
  const filteredAssets = useMemo(() => {
    return assets.filter((asset) => {
      const searchText = normalizeValue(search);

      const searchableFields = [
        asset.name,
        asset.id,
        asset.agentId,
        asset.hostname,
        asset.owner,
        asset.ipAddress,
        asset.region,
        asset.department,
        asset.environment,
      ];

      const matchesSearch =
        !searchText ||
        searchableFields.some((field) =>
          normalizeValue(field).includes(searchText)
        );

      const matchesProvider =
        provider === "All" ||
        normalizeProvider(asset.provider) === provider;

      const matchesType =
        type === "All" ||
        normalizeValue(asset.type) === normalizeValue(type);

      const matchesCriticality =
        criticality === "All" ||
        normalizeValue(asset.criticality) ===
          normalizeValue(criticality);

      const matchesPatchStatus =
        patchStatus === "All" ||
        normalizeValue(asset.patchStatus) ===
          normalizeValue(patchStatus);

      const matchesEnvironment =
        environment === "All" ||
        normalizeValue(asset.environment) ===
          normalizeValue(environment);

      return (
        matchesSearch &&
        matchesProvider &&
        matchesType &&
        matchesCriticality &&
        matchesPatchStatus &&
        matchesEnvironment
      );
    });
  }, [
    assets,
    search,
    provider,
    type,
    criticality,
    patchStatus,
    environment,
  ]);

  // Select provider card.
  const handleProviderClick = (providerId) => {
    setProvider((currentProvider) =>
      currentProvider === providerId ? "All" : providerId
    );

    setSearch("");
    setType("All");
    setCriticality("All");
    setPatchStatus("All");
    setEnvironment("All");
    setSelectedAsset(null);
  };

  // Reset all filters.
  const handleResetFilters = () => {
    setSearch("");
    setProvider("All");
    setType("All");
    setCriticality("All");
    setPatchStatus("All");
    setEnvironment("All");
    setSelectedAsset(null);
  };

  // Open add asset modal.
  const handleAddAsset = () => {
    setEditingAsset(null);
    setIsModalOpen(true);
  };

  // Open edit asset modal.
  const handleEditAsset = (asset) => {
    setSelectedAsset(null);
    setEditingAsset(asset);
    setIsModalOpen(true);
  };

  // Add or update asset.
  const handleSaveAsset = async (assetData) => {
    try {
      setError("");

      if (editingAsset) {
        const updatedAsset = await apiRequest(
          `/api/assets/${encodeURIComponent(editingAsset.id)}`,
          {
            method: "PUT",
            body: JSON.stringify(assetData),
          }
        );

        // Use server response, falling back to submitted data
        // if the backend returns an empty response.
        const savedAsset = updatedAsset || {
          ...editingAsset,
          ...assetData,
        };

        setAssets((previousAssets) =>
          previousAssets.map((asset) =>
            asset.id === editingAsset.id ? savedAsset : asset
          )
        );

        setEditingAsset(null);
        setSelectedAsset(null);
      } else {
        const newAsset = await apiRequest("/api/assets", {
          method: "POST",
          body: JSON.stringify(assetData),
        });

        if (newAsset) {
          setAssets((previousAssets) => [
            newAsset,
            ...previousAssets,
          ]);
        } else {
          await fetchAssets();
        }
      }

      setIsModalOpen(false);
      return true;
    } catch (err) {
      console.error("Error saving asset:", err);
      alert(`Unable to save asset: ${err.message}`);
      return false;
    }
  };

  // Delete asset.
  const handleDeleteAsset = async (assetId) => {
    const confirmDelete = window.confirm(
      "Are you sure you want to delete this asset?"
    );

    if (!confirmDelete) return;

    try {
      setError("");

      await apiRequest(
        `/api/assets/${encodeURIComponent(assetId)}`,
        {
          method: "DELETE",
        }
      );

      setAssets((previousAssets) =>
        previousAssets.filter((asset) => asset.id !== assetId)
      );

      if (selectedAsset?.id === assetId) {
        setSelectedAsset(null);
      }
    } catch (err) {
      console.error("Error deleting asset:", err);
      alert(`Unable to delete asset: ${err.message}`);
    }
  };

  // View asset details.
  const handleViewAsset = (asset) => {
    setSelectedAsset(asset);
  };

  // Close add/edit modal.
  const handleCloseModal = () => {
    setIsModalOpen(false);
    setEditingAsset(null);
  };

  return (
    <div className="asset-inventory-page">

      {/* PAGE HEADER */}
      <div className="asset-page-header">
        <div>
          <p className="asset-page-eyebrow">
            CLOUD SECURITY / INVENTORY
          </p>

          <h1>Asset Inventory</h1>

          <p className="asset-page-description">
            Discover, monitor, and manage your cloud infrastructure
            assets from one centralized workspace.
          </p>
        </div>

        <button
          className="asset-add-button"
          onClick={handleAddAsset}
        >
          <span>+</span>
          Add New Asset
        </button>
      </div>

      {/* LOADING STATE */}
      {loading && (
        <div className="asset-empty-state">
          Loading assets from server...
        </div>
      )}

      {/* ERROR STATE */}
      {error && !loading && (
        <div className="asset-empty-state">
          <p>Backend connection error: {error}</p>

          <button
            className="asset-primary-btn"
            onClick={fetchAssets}
          >
            Retry Connection
          </button>
        </div>
      )}

      {/* ASSET CONTENT */}
      {!loading && !error && (
        <>
          {/* OVERVIEW */}
          <AssetOverview assets={assets} />

          {/* CLOUD PROVIDER CARDS */}
          <section style={{ marginBottom: "25px" }}>
            <div
              style={{
                display: "flex",
                justifyContent: "space-between",
                alignItems: "center",
                flexWrap: "wrap",
                gap: "12px",
                marginBottom: "16px",
              }}
            >
              <div>
                <h2
                  style={{
                    color: "#f1f5f9",
                    fontSize: "19px",
                    margin: "0 0 6px",
                  }}
                >
                  Cloud Providers
                </h2>

                <p
                  style={{
                    color: "#94a3b8",
                    fontSize: "13px",
                    margin: 0,
                  }}
                >
                  Select a provider to view its registered assets.
                </p>
              </div>

              <button
                type="button"
                onClick={handleResetFilters}
                style={{
                  background:
                    provider === "All" ? "#164e63" : "#111c2e",
                  border: "1px solid #334155",
                  color: "#e2e8f0",
                  padding: "9px 14px",
                  borderRadius: "7px",
                  cursor: "pointer",
                  fontSize: "12px",
                }}
              >
                View All Providers
              </button>
            </div>

            <div
              style={{
                display: "grid",
                gridTemplateColumns:
                  "repeat(auto-fit, minmax(210px, 1fr))",
                gap: "15px",
              }}
            >
              {PROVIDERS.map((item) => {
                const isActive = provider === item.id;

                return (
                  <button
                    key={item.id}
                    type="button"
                    onClick={() => handleProviderClick(item.id)}
                    aria-pressed={isActive}
                    style={{
                      display: "flex",
                      alignItems: "center",
                      gap: "14px",
                      textAlign: "left",
                      width: "100%",
                      minWidth: 0,
                      padding: "19px",
                      borderRadius: "11px",
                      cursor: "pointer",
                      background: isActive
                        ? item.background
                        : "#111c2e",
                      border: `1px solid ${
                        isActive ? item.color : "#243247"
                      }`,
                      boxShadow: isActive
                        ? `0 0 0 2px ${item.color}22`
                        : "none",
                      transition: "all 0.2s ease",
                    }}
                  >
                    <span
                      style={{
                        width: "45px",
                        height: "45px",
                        flexShrink: 0,
                        display: "grid",
                        placeItems: "center",
                        borderRadius: "10px",
                        background: item.background,
                        color: item.color,
                        fontSize: "25px",
                      }}
                    >
                      {item.icon}
                    </span>

                    <span style={{ flex: 1, minWidth: 0 }}>
                      <strong
                        style={{
                          display: "block",
                          color: "#f8fafc",
                          fontSize: "15px",
                          marginBottom: "5px",
                        }}
                      >
                        {item.shortName}
                      </strong>

                      <span
                        style={{
                          display: "block",
                          color: "#94a3b8",
                          fontSize: "11px",
                          marginBottom: "8px",
                        }}
                      >
                        {item.description}
                      </span>

                      <strong
                        style={{
                          color: item.color,
                          fontSize: "20px",
                        }}
                      >
                        {providerCounts[item.id]}

                        <span
                          style={{
                            fontSize: "11px",
                            fontWeight: 400,
                            marginLeft: "5px",
                            color: "#94a3b8",
                          }}
                        >
                          Assets
                        </span>
                      </strong>
                    </span>

                    <span
                      style={{
                        color: item.color,
                        fontSize: "20px",
                      }}
                    >
                      {isActive ? "✓" : "›"}
                    </span>
                  </button>
                );
              })}
            </div>
          </section>

          {/* ACTIVE PROVIDER MESSAGE */}
          {provider !== "All" && (
            <div
              style={{
                background: "rgba(8, 145, 178, 0.10)",
                border: "1px solid rgba(8, 145, 178, 0.35)",
                color: "#a5f3fc",
                padding: "12px 16px",
                borderRadius: "8px",
                marginBottom: "18px",
                fontSize: "13px",
              }}
            >
              Showing {provider} assets: {filteredAssets.length} found.

              <button
                type="button"
                onClick={handleResetFilters}
                style={{
                  marginLeft: "12px",
                  background: "transparent",
                  border: 0,
                  color: "#67e8f9",
                  cursor: "pointer",
                  textDecoration: "underline",
                }}
              >
                Clear selection
              </button>
            </div>
          )}

          {/* FILTERS */}
          <AssetFilters
            search={search}
            setSearch={setSearch}
            provider={provider}
            setProvider={setProvider}
            type={type}
            setType={setType}
            criticality={criticality}
            setCriticality={setCriticality}
            patchStatus={patchStatus}
            setPatchStatus={setPatchStatus}
            environment={environment}
            setEnvironment={setEnvironment}
            onReset={handleResetFilters}
          />

          {/* FILTERED ASSET TABLE */}
          <AssetTable
            assets={filteredAssets}
            onViewAsset={handleViewAsset}
            onEditAsset={handleEditAsset}
            onDeleteAsset={handleDeleteAsset}
          />

          {/* ASSET DETAILS */}
          <AssetDetails
            asset={selectedAsset}
            onClose={() => setSelectedAsset(null)}
            onEdit={handleEditAsset}
          />
        </>
      )}

      {/* ADD / EDIT ASSET MODAL */}
      <AddAssetModal
        isOpen={isModalOpen}
        onClose={handleCloseModal}
        onSave={handleSaveAsset}
        editingAsset={editingAsset}
      />
    </div>
  );
}

export default AssetInventoryPage;
