import React, { useState, useEffect, useCallback } from 'react';
import axios from 'axios';
import './App.css';

const INITIAL_FORM = {
  transactionId: '',
  accountId: '',
  transactionType: 'CREDIT',
  amount: '',
  currency: 'USD',
  sequenceNumber: '',
  requestId: ''
};

function App() {
  const [transactions, setTransactions] = useState([]);
  const [summary, setSummary] = useState({});
  const [formData, setFormData] = useState(INITIAL_FORM);
  const [searchId, setSearchId] = useState('');
  const [searchResult, setSearchResult] = useState(null);
  const [message, setMessage] = useState('');
  const [messageType, setMessageType] = useState('');
  const [loading, setLoading] = useState(false);
  const [searchLoading, setSearchLoading] = useState(false);

  const fetchAll = useCallback(async () => {
    try {
      const [txRes, sumRes] = await Promise.all([
        axios.get('/api/v1/transactions'),
        axios.get('/api/v1/transactions/summary')
      ]);
      setTransactions(txRes.data);
      setSummary(sumRes.data);
    } catch (err) {
      console.error('Failed to fetch data', err);
    }
  }, []);

  useEffect(() => {
    fetchAll();
  }, [fetchAll]);

  const handleChange = (e) => {
    setFormData({ ...formData, [e.target.name]: e.target.value });
  };

  const showMessage = (text, type) => {
    setMessage(text);
    setMessageType(type);
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    setLoading(true);
    setMessage('');
    try {
      const payload = {
        ...formData,
        amount: parseFloat(formData.amount),
        sequenceNumber: parseInt(formData.sequenceNumber, 10)
      };
      await axios.post('/api/v1/transactions', payload);
      showMessage(`✅ Transaction "${formData.transactionId}" processed successfully.`, 'msg-success');
      setFormData(INITIAL_FORM);
      await fetchAll();
    } catch (err) {
      if (err.response?.status === 409) {
        showMessage(`⚠️ Duplicate: ${err.response.data.message}`, 'msg-duplicate');
      } else if (err.response?.status === 400) {
        const errors = err.response.data?.errors || err.response.data?.message || 'Validation error';
        showMessage(`❌ Validation Error: ${JSON.stringify(errors)}`, 'msg-error');
      } else {
        showMessage(`❌ Error: ${err.response?.data?.message || err.message}`, 'msg-error');
      }
    } finally {
      setLoading(false);
    }
  };

  const handleSearch = async () => {
    if (!searchId.trim()) return;
    setSearchLoading(true);
    setSearchResult(null);
    try {
      const res = await axios.get(`/api/v1/transactions/${searchId.trim()}`);
      setSearchResult({ data: res.data, error: null });
    } catch (err) {
      setSearchResult({
        data: null,
        error: err.response?.status === 404
          ? `Transaction "${searchId}" not found.`
          : err.response?.data?.message || err.message
      });
    } finally {
      setSearchLoading(false);
    }
  };

  const STATUS_ORDER = ['PROCESSING', 'PROCESSED', 'RECEIVED', 'RETRY_PENDING', 'FAILED', 'DUPLICATE'];

  return (
    <div className="app">
      <header className="app-header">
        <h1>Idempotent Transaction Processor</h1>
        <p className="app-subtitle">Safely process transactions with built-in idempotency and duplicate detection</p>
      </header>

      {/* Summary */}
      <section className="card summary-section">
        <h2>Processing Summary</h2>
        <div className="summary-grid">
          {STATUS_ORDER.map(status => (
            <div key={status} className={`summary-item summary-${status.toLowerCase()}`}>
              <span className="summary-count">{summary[status] ?? 0}</span>
              <span className="summary-label">{status.replace('_', ' ')}</span>
            </div>
          ))}
        </div>
      </section>

      <div className="main-content">
        {/* Submit Form */}
        <section className="card form-section">
          <h2>Submit Transaction</h2>
          <form onSubmit={handleSubmit} noValidate>
            <div className="form-group">
              <label>Transaction ID <span className="required">*</span></label>
              <input
                name="transactionId"
                value={formData.transactionId}
                placeholder="e.g. TXN-001"
                onChange={handleChange}
                required
              />
            </div>
            <div className="form-group">
              <label>Account ID <span className="required">*</span></label>
              <input
                name="accountId"
                value={formData.accountId}
                placeholder="e.g. ACC-123"
                onChange={handleChange}
                required
              />
            </div>
            <div className="form-row">
              <div className="form-group">
                <label>Type</label>
                <select name="transactionType" value={formData.transactionType} onChange={handleChange}>
                  <option value="CREDIT">CREDIT</option>
                  <option value="DEBIT">DEBIT</option>
                </select>
              </div>
              <div className="form-group">
                <label>Currency</label>
                <select name="currency" value={formData.currency} onChange={handleChange}>
                  <option value="USD">USD</option>
                  <option value="EUR">EUR</option>
                  <option value="GBP">GBP</option>
                  <option value="INR">INR</option>
                </select>
              </div>
            </div>
            <div className="form-row">
              <div className="form-group">
                <label>Amount <span className="required">*</span></label>
                <input
                  name="amount"
                  type="number"
                  step="0.01"
                  min="0.01"
                  value={formData.amount}
                  placeholder="0.00"
                  onChange={handleChange}
                  required
                />
              </div>
              <div className="form-group">
                <label>Sequence Number <span className="required">*</span></label>
                <input
                  name="sequenceNumber"
                  type="number"
                  min="1"
                  value={formData.sequenceNumber}
                  placeholder="1"
                  onChange={handleChange}
                  required
                />
              </div>
            </div>
            <div className="form-group">
              <label>Request ID <span className="required">*</span> <span className="hint">(Idempotency Key)</span></label>
              <input
                name="requestId"
                value={formData.requestId}
                placeholder="Unique key per request attempt"
                onChange={handleChange}
                required
              />
            </div>
            <button type="submit" className="btn-primary" disabled={loading}>
              {loading ? 'Processing…' : 'Process Transaction'}
            </button>
          </form>
          {message && (
            <div className={`message ${messageType}`} role="alert">
              {message}
            </div>
          )}
        </section>

        {/* Check Status */}
        <section className="card status-section">
          <h2>Check Transaction Status</h2>
          <p className="section-hint">Look up any transaction by its business Transaction ID.</p>
          <div className="search-row">
            <input
              value={searchId}
              placeholder="Enter Transaction ID"
              onChange={(e) => setSearchId(e.target.value)}
              onKeyDown={(e) => e.key === 'Enter' && handleSearch()}
            />
            <button className="btn-secondary" onClick={handleSearch} disabled={searchLoading}>
              {searchLoading ? '…' : 'Search'}
            </button>
          </div>
          {searchResult && (
            <div className={`search-result ${searchResult.error ? 'search-error' : 'search-found'}`}>
              {searchResult.error ? (
                <p>⚠️ {searchResult.error}</p>
              ) : (
                <table className="result-table">
                  <tbody>
                    <tr><th>Transaction ID</th><td>{searchResult.data.transactionId}</td></tr>
                    <tr><th>Account ID</th><td>{searchResult.data.accountId}</td></tr>
                    <tr><th>Type</th><td>{searchResult.data.transactionType}</td></tr>
                    <tr><th>Amount</th><td>{searchResult.data.amount} {searchResult.data.currency}</td></tr>
                    <tr><th>Status</th><td><span className={`status-badge status-${searchResult.data.status?.toLowerCase()}`}>{searchResult.data.status}</span></td></tr>
                    <tr><th>Request ID</th><td>{searchResult.data.requestId}</td></tr>
                    <tr><th>Sequence</th><td>{searchResult.data.sequenceNumber}</td></tr>
                    <tr><th>Created</th><td>{new Date(searchResult.data.createdAt).toLocaleString()}</td></tr>
                    <tr><th>Updated</th><td>{new Date(searchResult.data.updatedAt).toLocaleString()}</td></tr>
                  </tbody>
                </table>
              )}
            </div>
          )}
        </section>
      </div>

      {/* Transactions Table */}
      <section className="card history-section">
        <div className="history-header">
          <h2>All Transactions</h2>
          <button className="btn-outline" onClick={fetchAll}>↻ Refresh</button>
        </div>
        {transactions.length === 0 ? (
          <p className="empty-state">No transactions yet. Submit one above to get started.</p>
        ) : (
          <div className="table-wrapper">
            <table>
              <thead>
                <tr>
                  <th>Transaction ID</th>
                  <th>Account</th>
                  <th>Type</th>
                  <th>Amount</th>
                  <th>Seq #</th>
                  <th>Status</th>
                  <th>Request ID</th>
                  <th>Created</th>
                </tr>
              </thead>
              <tbody>
                {transactions.map((tx) => (
                  <tr key={tx.requestId}>
                    <td>{tx.transactionId}</td>
                    <td>{tx.accountId}</td>
                    <td>
                      <span className={`type-badge type-${tx.transactionType?.toLowerCase()}`}>
                        {tx.transactionType}
                      </span>
                    </td>
                    <td className="amount-cell">
                      {parseFloat(tx.amount).toLocaleString(undefined, { minimumFractionDigits: 2 })} {tx.currency}
                    </td>
                    <td>{tx.sequenceNumber}</td>
                    <td>
                      <span className={`status-badge status-${tx.status?.toLowerCase()}`}>
                        {tx.status}
                      </span>
                    </td>
                    <td className="mono">{tx.requestId}</td>
                    <td>{new Date(tx.createdAt).toLocaleString()}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </div>
  );
}

export default App;
