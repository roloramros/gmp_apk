require('dotenv').config();
const express = require('express');
const cors = require('cors');
const pool = require('./db/pool');

const app = express();
app.use(cors());
app.use(express.json());

const authRoutes = require('./routes/auth');
app.use('/', authRoutes);
const staffRoutes = require('./routes/staff');
app.use('/', staffRoutes);
const superAdminRoutes = require('./routes/superAdmin');
app.use('/', superAdminRoutes);
const materialsRoutes = require('./routes/materials');
app.use('/materials', materialsRoutes);
const jobsRoutes = require('./routes/jobs');
app.use('/jobs', jobsRoutes);
const syncRoutes = require('./routes/sync');
app.use('/sync', syncRoutes);
const notesRoutes = require('./routes/notes');
app.use('/notes', notesRoutes);
const quotesRoutes = require('./routes/quotes');
app.use('/quotes', quotesRoutes);
const quoteTemplatesRoutes = require('./routes/quoteTemplates');
app.use('/quote-templates', quoteTemplatesRoutes);
const deviceTokensRoutes = require('./routes/deviceTokens');
app.use('/device-tokens', deviceTokensRoutes);
const catalogKitsRoutes = require('./routes/catalogKits');
app.use('/catalog-kits', catalogKitsRoutes);
const catalogProductsRoutes = require('./routes/catalogProducts');
app.use('/catalog-products', catalogProductsRoutes);
const galleryRoutes = require('./routes/gallery');
app.use('/gallery', galleryRoutes);
const companyProfileRoutes = require('./routes/companyProfile');
app.use('/', companyProfileRoutes);
const publicRoutes = require('./routes/public');
app.use('/public', publicRoutes);
const appVersionRoutes = require('./routes/appVersion');
app.use('/app', appVersionRoutes);

app.get('/health', async (req, res) => {
  try {
    const result = await pool.query('SELECT NOW()');
    res.json({ status: 'ok', db_time: result.rows[0].now });
  } catch (err) {
    console.error(err);
    res.status(500).json({ status: 'error', message: 'DB connection failed' });
  }
});

const PORT = process.env.PORT || 3002;
app.listen(PORT, () => {
  console.log(`GMP Offline API listening on port ${PORT}`);
});
