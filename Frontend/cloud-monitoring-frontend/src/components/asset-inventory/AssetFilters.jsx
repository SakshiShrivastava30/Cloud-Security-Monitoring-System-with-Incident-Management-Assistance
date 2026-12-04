import React from "react";

import {
  cloudProviders,
  assetTypes,
  criticalityLevels,
  patchStatuses,
  environments,
} from "../../data/assetData";

function AssetFilters({
  search,
  setSearch,
  provider,
  setProvider,
  type,
  setType,
  criticality,
  setCriticality,
  patchStatus,
  setPatchStatus,
  environment,
  setEnvironment,
  onReset,
}) {
  return (
    <section className="asset-filters">
      <div className="asset-filter-header">
        <div>
          <h3>Asset Inventory</h3>
          <p>Search and filter your registered infrastructure assets.</p>
        </div>

        <button type="button" className="asset-reset-btn" onClick={onReset}>
          ↻ Reset Filters
        </button>
      </div>

      <div className="asset-filter-controls">
        <div className="asset-search-box">
          <span>⌕</span>
          <input
            type="search"
            placeholder="Search name, ID, agent ID, owner, IP..."
            value={search}
            onChange={(event) => setSearch(event.target.value)}
          />
        </div>

        <select value={provider} onChange={(e) => setProvider(e.target.value)}>
          <option value="All">All Providers</option>
          {cloudProviders.map((item) => (
            <option key={item} value={item}>{item}</option>
          ))}
        </select>

        <select value={type} onChange={(e) => setType(e.target.value)}>
          <option value="All">All Asset Types</option>
          {assetTypes.map((item) => (
            <option key={item} value={item}>{item}</option>
          ))}
        </select>

        <select
          value={criticality}
          onChange={(e) => setCriticality(e.target.value)}
        >
          <option value="All">All Criticality</option>
          {criticalityLevels.map((item) => (
            <option key={item} value={item}>{item}</option>
          ))}
        </select>

        <select
          value={patchStatus}
          onChange={(e) => setPatchStatus(e.target.value)}
        >
          <option value="All">All Patch Status</option>
          {patchStatuses.map((item) => (
            <option key={item} value={item}>{item}</option>
          ))}
        </select>

        <select
          value={environment}
          onChange={(e) => setEnvironment(e.target.value)}
        >
          <option value="All">All Environments</option>
          {environments.map((item) => (
            <option key={item} value={item}>{item}</option>
          ))}
        </select>
      </div>
    </section>
  );
}

export default AssetFilters;