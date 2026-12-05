"""merge password reset and hardening

Revision ID: c7e1f0a2b3d4
Revises: a1b2c3d4e5f6, b9a4c1d27e30
Create Date: 2026-12-06 03:44:14.941114
"""
from alembic import op
import sqlalchemy as sa


revision = 'c7e1f0a2b3d4'
down_revision = ('a1b2c3d4e5f6', 'b9a4c1d27e30')
branch_labels = None
depends_on = None


def upgrade() -> None:
    pass


def downgrade() -> None:
    pass
