module Api
  module V1
    class ProductsController < ApplicationController
      def index
        render json: retail.catalog.map(&:as_json)
      end
    end
  end
end
